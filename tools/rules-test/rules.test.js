// Run: cd tools/rules-test && npm i && npm test   (needs Java for the emulator)
// Covers stage-1 acceptance rows 1-5 and 10-style rejections at rule level.
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const { doc, setDoc, getDoc, updateDoc, writeBatch, Timestamp } = require('firebase/firestore');
const { test, before, after, beforeEach } = require('node:test');
const fs = require('fs');

const MAIN = 'eyalyagen123@gmail.com';
const USER = 'user@example.com';
const H = 'a'.repeat(24), H2 = 'b'.repeat(24);
const now = () => Math.floor(Date.now() / 1000);
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-shmira',
    firestore: { rules: fs.readFileSync('../../firestore.rules', 'utf8') },
  });
});
after(() => env.cleanup());
beforeEach(() => env.clearFirestore());

const seedInvite = (hash, over = {}) => env.withSecurityRulesDisabled(c =>
  setDoc(doc(c.firestore(), 'config', 'invite-' + hash),
    Object.assign({ kind: 'user', main: MAIN, ts: now(), days: 30, status: 'active' }, over)));
const userDb = (email = USER) => env.authenticatedContext('u-' + email, { email }).firestore();
const burn = (db, hash, b) => b.update(doc(db, 'config', 'invite-' + hash),
  { status: 'used', used_by: USER, used_ts: now() });
const deviceDoc = (hash, over = {}) => Object.assign({
  code: 'DEV1', email: USER, main: MAIN, name: 'n', invite_hash: hash,
  expires: now() + 30 * 86400, registered: now(), ts: now(),
}, over);

test('1: activation with a 6-day-old 30-day code gives full 30 days', async () => {
  await seedInvite(H, { ts: now() - 6 * 86400 });
  const db = userDb(), b = writeBatch(db);
  burn(db, H, b); b.set(doc(db, 'devices', 'DEV1'), deviceDoc(H));
  await assertSucceeds(b.commit());
});

test('2: code older than 7 days is rejected', async () => {
  await seedInvite(H, { ts: now() - 8 * 86400 });
  const db = userDb(), b = writeBatch(db);
  burn(db, H, b); b.set(doc(db, 'devices', 'DEV1'), deviceDoc(H));
  await assertFails(b.commit());
});

test('device create without burning the invite is rejected', async () => {
  await seedInvite(H);
  await assertFails(setDoc(doc(userDb(), 'devices', 'DEV1'), deviceDoc(H)));
});

test('burning an already-used invite again is rejected (code used once)', async () => {
  await seedInvite(H, { status: 'used', used_by: 'other@example.com' });
  const db = userDb(), b = writeBatch(db);
  burn(db, H, b); b.set(doc(db, 'devices', 'DEV1'), deviceDoc(H));
  await assertFails(b.commit());
});

test('expiry longer than the invite allows is rejected', async () => {
  await seedInvite(H);
  const db = userDb(), b = writeBatch(db);
  burn(db, H, b); b.set(doc(db, 'devices', 'DEV1'), deviceDoc(H, { expires: now() + 90 * 86400 }));
  await assertFails(b.commit());
});

test('unlimited invite requires expires == 0 written explicitly', async () => {
  await seedInvite(H, { days: 0 });
  let db = userDb(), b = writeBatch(db);
  burn(db, H, b); b.set(doc(db, 'devices', 'DEV1'), deviceDoc(H, { expires: 0 }));
  await assertSucceeds(b.commit());
  await env.clearFirestore(); await seedInvite(H, { days: 0 });
  db = userDb(); b = writeBatch(db); burn(db, H, b);
  const d = deviceDoc(H); delete d.expires; b.set(doc(db, 'devices', 'DEV1'), d);
  await assertFails(b.commit());
});

test('4: early renewal adds to remaining days', async () => {
  await seedInvite(H2);
  const oldExp = now() + 5 * 86400;
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), 'devices', 'DEV1'),
    deviceDoc(H, { expires: oldExp })));
  const db = userDb(), b = writeBatch(db);
  burn(db, H2, b);
  b.update(doc(db, 'devices', 'DEV1'), { invite_hash: H2, expires: oldExp + 30 * 86400, registered: now() });
  await assertSucceeds(b.commit());
});

test('renewal cannot grant more than remaining + invite days', async () => {
  await seedInvite(H2);
  const oldExp = now() + 5 * 86400;
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), 'devices', 'DEV1'),
    deviceDoc(H, { expires: oldExp })));
  const db = userDb(), b = writeBatch(db);
  burn(db, H2, b);
  b.update(doc(db, 'devices', 'DEV1'), { invite_hash: H2, expires: oldExp + 60 * 86400, registered: now() });
  await assertFails(b.commit());
});

test('renewal that changes other device fields is rejected', async () => {
  await seedInvite(H2);
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), 'devices', 'DEV1'), deviceDoc(H)));
  const db = userDb(), b = writeBatch(db);
  burn(db, H2, b);
  b.update(doc(db, 'devices', 'DEV1'), { invite_hash: H2, expires: now() + 60 * 86400, registered: now(), main: 'x@y.z' });
  await assertFails(b.commit());
});

test('supervisor activation: burn + supervisors doc atomically', async () => {
  await seedInvite(H, { kind: 'supervisor', days: 0, devices: ['DEV1'] });
  const db = userDb(), b = writeBatch(db);
  burn(db, H, b);
  b.set(doc(db, 'supervisors', USER), { email: USER, main: MAIN, devices: ['DEV1'],
    invite_hash: H, status: 'active', created_ts: now() });
  await assertSucceeds(b.commit());
});
