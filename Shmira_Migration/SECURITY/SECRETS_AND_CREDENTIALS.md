# Secrets & Credentials
NOT in this package, deliberately: release.keystore, signing passwords,
Firebase service-account keys, any tokens. build.sh password is a placeholder.
google-services.json IS included (public client identifiers, not a secret).
To continue: owner transfers release.keystore separately over a secure channel
(never inside a shareable download link), OR create a new key, register its
SHA-1 in Firebase, and accept clean reinstalls on all phones.
Never commit keystore/passwords to git or paste them into chat/AI tools.
