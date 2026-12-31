#!/usr/bin/env python3
"""Generate every duplicated list/constant in Shmira from data/registry.json.

Single source of truth: data/registry.json
  - catalog (name/pkg/category/desc/icon/open/aliases)
  - system_basic + extra_basic_open  -> open-by-default everywhere
  - sites (categories/extra_default/infra) -> app + hosting/config.json + panel
  - category_order + category_rules -> app + panel
  - constants (main email, Firebase, hosting, design, profiles, durations)

Run after every registry change, before building/deploying:
  python3 tools/gen-registry.py           # rewrite generated blocks
  python3 tools/gen-registry.py --check   # verify only, exit 1 on drift
  python3 tools/gen-registry.py --icons   # also list catalog apps w/o real icon
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REG = ROOT / "data/registry.json"
CHECK = "--check" in sys.argv
SHOW_ICONS = "--icons" in sys.argv
changed = []
problems = []


def jstr(s):
    return json.dumps(s, ensure_ascii=False)


def load():
    return json.loads(REG.read_text(encoding="utf-8"))


def basic_open(reg):
    return ([a["pkg"] for a in reg["catalog"] if a["open"]]
            + reg["system_basic"] + reg["extra_basic_open"])


def default_hosts(reg):
    hosts = [s["host"] for c in reg["sites"]["categories"] for s in c["sites"]]
    hosts += [s["host"] for s in reg["sites"]["extra_default"]]
    return hosts


def validate(reg):
    pkgs = [a["pkg"] for a in reg["catalog"]]
    if len(pkgs) != len(set(pkgs)):
        problems.append("duplicate catalog packages")
    open_pkgs = basic_open(reg)
    if len(open_pkgs) != len(set(open_pkgs)):
        dup = sorted({p for p in open_pkgs if open_pkgs.count(p) > 1})
        problems.append(f"duplicate open-by-default packages: {dup}")
    closed = {c["pkg"] for c in reg["closed_by_decision"]}
    if closed & set(open_pkgs):
        problems.append(f"closed-by-decision still open: {sorted(closed & set(open_pkgs))}")
    if closed & set(pkgs):
        problems.append("closed-by-decision must not be in catalog (use open:false)")
    order = reg["category_order"]
    for a in reg["catalog"]:
        if a["category"] not in order:
            problems.append(f"catalog category not in category_order: {a['category']}")
    for r in reg["category_rules"]:
        if r["category"] not in order:
            problems.append(f"rule category not in category_order: {r['category']}")
    hosts = default_hosts(reg)
    if len(hosts) != len(set(hosts)):
        problems.append("duplicate default site hosts")
    infra = reg["sites"]["infra"]
    if len(infra) != len(set(infra)):
        problems.append("duplicate infra hosts")
    for name, prof in reg["constants"]["profiles"].items():
        if prof["packages"] == "ALL_BASIC_OPEN":
            continue
        for p in prof["packages"]:
            if p not in open_pkgs:
                problems.append(f"profile {name} package not open-by-default: {p}")
    # icon / alias coverage (report, not fatal except orphan icons)
    icon_dir = ROOT / "res/drawable-nodpi"
    have = {p.stem for p in icon_dir.glob("store_*.png")} if icon_dir.exists() else set()
    want = {}
    for a in reg["catalog"]:
        res = "store_" + re.sub(r"[^a-z0-9]", "_", a["pkg"].lower())
        want[res] = a
    missing_icons = [want[r]["name"] for r in sorted(want) if r not in have]
    orphan_icons = sorted(have - set(want))
    missing_alias = [a["name"] for a in reg["catalog"] if not a.get("aliases")]
    print(f"icons: {len(want) - len(missing_icons)}/{len(want)} catalog apps have a real icon; "
          f"{len(missing_icons)} use emoji fallback")
    if SHOW_ICONS:
        print("  missing icon:", ", ".join(missing_icons))
    if orphan_icons:
        print(f"  WARNING orphan icon files (no catalog app): {orphan_icons}")
    print(f"aliases: {len(reg['catalog']) - len(missing_alias)}/{len(reg['catalog'])} "
          f"catalog apps have a Play-name alias")
    if SHOW_ICONS:
        print("  missing alias:", ", ".join(missing_alias))
    return open_pkgs


def write(path, new_text):
    old = path.read_text(encoding="utf-8") if path.exists() else None
    if old == new_text:
        return
    changed.append(str(path.relative_to(ROOT)))
    if not CHECK:
        path.write_text(new_text, encoding="utf-8")


def replace_block(path, begin, end, block):
    text = path.read_text(encoding="utf-8")
    if begin not in text or end not in text:
        problems.append(f"markers missing in {path.relative_to(ROOT)}: {begin[:60]}")
        return
    new = re.sub(re.escape(begin) + r".*?" + re.escape(end),
                 lambda _: begin + "\n" + block + "\n" + end, text, count=1, flags=re.S)
    write(path, new)


def java_str_array(values, indent="        "):
    lines = []
    for i in range(0, len(values), 4):
        lines.append(indent + ", ".join(jstr(v) for v in values[i:i + 4])
                     + ("," if i + 4 < len(values) else ""))
    return "\n".join(lines)


def main():
    reg = load()
    open_pkgs = validate(reg)
    const = reg["constants"]
    fb = const["firebase"]

    # ---- generated Java constants ----
    registry_java = f"""package com.shmira.app;

// GENERATED from data/registry.json by tools/gen-registry.py — do not edit.
public final class Registry {{
    public static final String MAIN_EMAIL = {jstr(const['main_email'])};
    public static final String HOSTING_BASE = {jstr(const['hosting_base'])};
    public static final String FIREBASE_PROJECT = {jstr(fb['project_id'])};
    public static final String FIREBASE_API_KEY = {jstr(fb['android_api_key'])};
    public static final String WEB_CLIENT_ID = {jstr(fb['web_client_id'])};
    public static final String DESIGN_PRIMARY = {jstr(const['design_defaults']['primary'])};
    public static final String DESIGN_SUCCESS = {jstr(const['design_defaults']['success'])};
    public static final String DESIGN_BG = {jstr(const['design_defaults']['bg'])};
    public static final String DESIGN_CARD = {jstr(const['design_defaults']['card'])};
    public static final String DESIGN_INK = {jstr(const['design_defaults']['ink'])};
    private Registry() {{}}
}}
"""
    write(ROOT / "src/com/shmira/app/Registry.java", registry_java)

    # ---- Catalog.java items + aliases ----
    items = "\n".join(
        f'        a.add(new Item({jstr(a["name"])}, {jstr(a["pkg"])}, '
        f'{jstr(a["category"])}, {jstr(a["desc"])}, {jstr(a["icon"])}));'
        for a in reg["catalog"])
    replace_block(ROOT / "src/com/shmira/app/Catalog.java",
                  "        // BEGIN GENERATED CATALOG ITEMS (data/registry.json)",
                  "        // END GENERATED CATALOG ITEMS", items)
    alias_lines = []
    first = True
    for a in reg["catalog"]:
        if not a.get("aliases"):
            continue
        kw = "if" if first else "else if"
        first = False
        alias_lines.append(
            f'        {kw} ({jstr(a["pkg"])}.equals(pkg)) extra = {jstr("|".join(a["aliases"]))};')
    replace_block(ROOT / "src/com/shmira/app/Catalog.java",
                  "        // BEGIN GENERATED ALIASES (data/registry.json)",
                  "        // END GENERATED ALIASES", "\n".join(alias_lines))

    # ---- Store.java open-by-default switch ----
    cases = []
    groups = [("catalog open-by-default", [a["pkg"] for a in reg["catalog"] if a["open"]]),
              ("system basic", reg["system_basic"]),
              ("extra basic (legacy open, preserved)", reg["extra_basic_open"])]
    for label, pkgs in groups:
        cases.append(f"            // {label} ({len(pkgs)})")
        cases += [f'            case {jstr(p)}:' for p in pkgs]
    cases.append("            // Closed by decision (not open): "
                 + ", ".join(c["pkg"] for c in reg["closed_by_decision"]))
    replace_block(ROOT / "src/com/shmira/app/Store.java",
                  "            // BEGIN GENERATED BASIC OPEN (data/registry.json)",
                  "            // END GENERATED BASIC OPEN", "\n".join(cases))

    # ---- MainActivity sites / category rules / order / durations ----
    main_java = ROOT / "src/com/shmira/app/MainActivity.java"
    sites_block = (
        "    private static final String[] DEFAULT_SITES = {\n"
        + java_str_array(default_hosts(reg)) + "\n    };\n"
        + "    private static final String[] INFRA_SITES = {\n"
        + java_str_array(reg["sites"]["infra"]) + "\n    };")
    replace_block(main_java,
                  "    // BEGIN GENERATED SITES (data/registry.json)",
                  "    // END GENERATED SITES", sites_block)
    cat_rows = []
    for c in reg["sites"]["categories"]:
        vals = [c["name"]] + [f'{s["host"]}|{s["label"]}' for s in c["sites"]]
        cat_rows.append("        {" + ", ".join(jstr(v) for v in vals) + "}")
    replace_block(main_java,
                  "    // BEGIN GENERATED SITE CATEGORIES (data/registry.json)",
                  "    // END GENERATED SITE CATEGORIES",
                  "    private static final String[][] SITE_CATEGORIES = {\n"
                  + ",\n".join(cat_rows) + "\n    };")
    rule_lines = []
    for r in reg["category_rules"]:
        keys = ", ".join(jstr(k) for k in r["keywords"])
        rule_lines.append(f"        if (containsAny(t, {keys}))\n"
                          f"            return {jstr(r['category'])};")
    replace_block(main_java,
                  "        // BEGIN GENERATED CATEGORY RULES (data/registry.json)",
                  "        // END GENERATED CATEGORY RULES", "\n".join(rule_lines))
    replace_block(main_java,
                  "        // BEGIN GENERATED CATEGORY ORDER (data/registry.json)",
                  "        // END GENERATED CATEGORY ORDER",
                  "        final String[] order = {\n"
                  + java_str_array(reg["category_order"], "            ") + "};")
    durations = const["subscription_durations"]
    dur_block = ("            final String[] labels = {"
                 + ", ".join(jstr(d["label"]) for d in durations) + "};\n"
                 + "            final int[] daysArr = {"
                 + ", ".join(str(d["days"]) for d in durations) + "};")
    replace_block(main_java,
                  "            // BEGIN GENERATED SUBSCRIPTION DURATIONS (data/registry.json)",
                  "            // END GENERATED SUBSCRIPTION DURATIONS", dur_block)

    # ---- panel (hosting/index.html) ----
    panel = ROOT / "hosting/index.html"
    catalog_rows = [[a["name"], a["pkg"], 1 if a["open"] else 0, a["category"]]
                    for a in reg["catalog"]]
    panel_block = "\n".join([
        "const CATALOG=" + json.dumps(catalog_rows, ensure_ascii=False) + ";",
        "const SYSTEM_BASIC=" + json.dumps(reg["system_basic"], ensure_ascii=False) + ";",
        "const EXTRA_BASIC=" + json.dumps(reg["extra_basic_open"], ensure_ascii=False) + ";",
        "// Every package open by default on the device (catalog+system+extra).",
        "// Publishing from the panel sends this full set, so it can never",
        "// silently close an app that was open in the app.",
        "const BASIC_OPEN=[...CATALOG.filter(a=>a[2]).map(a=>a[1]),...SYSTEM_BASIC,...EXTRA_BASIC];",
        "const CATEGORY_ORDER=" + json.dumps(reg["category_order"], ensure_ascii=False) + ";",
        "const CATEGORY_RULES=" + json.dumps(
            [[r["category"], r["keywords"]] for r in reg["category_rules"]],
            ensure_ascii=False) + ";",
        "const DEFAULT_SITES=" + json.dumps(default_hosts(reg), ensure_ascii=False) + ";",
        "const INFRA_SITES=" + json.dumps(reg["sites"]["infra"], ensure_ascii=False) + ";",
        "const SITE_CATEGORIES=" + json.dumps(
            [[c["name"]] + [f'{s["host"]}|{s["label"]}' for s in c["sites"]]
             for c in reg["sites"]["categories"]], ensure_ascii=False) + ";",
    ])
    replace_block(panel,
                  "// BEGIN GENERATED CATALOG — do not edit by hand; run: python3 tools/gen-registry.py",
                  "// END GENERATED CATALOG", panel_block)
    const_block = "\n".join([
        f"const MAIN_EMAIL={jstr(const['main_email'])};",
        "const FIREBASE_CONFIG=" + json.dumps({
            "apiKey": fb["web_api_key"], "authDomain": fb["auth_domain"],
            "projectId": fb["project_id"], "storageBucket": fb["storage_bucket"],
            "messagingSenderId": fb["messaging_sender_id"], "appId": fb["web_app_id"]},
            ensure_ascii=False) + ";",
        "const DESIGN_DEFAULTS=" + json.dumps(const["design_defaults"], ensure_ascii=False) + ";",
        "const PROFILES=" + json.dumps(const["profiles"], ensure_ascii=False) + ";",
        "const SUBSCRIPTION_DURATIONS=" + json.dumps(
            const["subscription_durations"], ensure_ascii=False) + ";",
    ])
    replace_block(panel,
                  "// BEGIN GENERATED CONSTANTS — do not edit by hand; run: python3 tools/gen-registry.py",
                  "// END GENERATED CONSTANTS", const_block)
    options = "\n".join(
        f'        <option value="{d["days"]}"{" selected" if d["days"] == 30 else ""}>'
        f'{d["label"]}</option>' for d in durations)
    replace_block(panel,
                  "        <!-- BEGIN GENERATED SUBSCRIPTION OPTIONS (data/registry.json) -->",
                  "        <!-- END GENERATED SUBSCRIPTION OPTIONS -->", options)

    # ---- hosting/config.json (server-pulled browser lists) ----
    config = {
        "support_text": reg["remote_config"]["support_text"],
        "announcement": reg["remote_config"]["announcement"],
        "infra_sites": reg["sites"]["infra"],
        "default_sites": default_hosts(reg),
    }
    write(ROOT / "hosting/config.json",
          json.dumps(config, ensure_ascii=False, indent=1) + "\n")

    # ---- firestore.rules main email ----
    rules_path = ROOT / "firestore.rules"
    rules = rules_path.read_text(encoding="utf-8")
    new_rules = re.sub(r"myEmail\(\) == '[^']+'",
                       f"myEmail() == '{const['main_email']}'", rules, count=1)
    write(rules_path, new_rules)

    # ---- google-services.json ----
    gs = {
        "project_info": {
            "project_number": fb["project_number"],
            "project_id": fb["project_id"],
            "storage_bucket": fb["storage_bucket"],
        },
        "client": [{
            "client_info": {
                "mobilesdk_app_id": fb["android_app_id"],
                "android_client_info": {"package_name": fb["package_name"]},
            },
            "oauth_client": [
                {"client_id": fb["android_client_id"], "client_type": 1,
                 "android_info": {"package_name": fb["package_name"],
                                  "certificate_hash": fb["certificate_hash"]}},
                {"client_id": fb["web_client_id"], "client_type": 3},
            ],
            "api_key": [{"current_key": fb["android_api_key"]}],
            "services": {"appinvite_service": {"other_platform_oauth_client": [
                {"client_id": fb["web_client_id"], "client_type": 3}]}},
        }],
        "configuration_version": "1",
    }
    write(ROOT / "google-services.json",
          json.dumps(gs, ensure_ascii=False, indent=2) + "\n")

    # ---- version consistency (build.sh is the single version source) ----
    build = (ROOT / "build.sh").read_text(encoding="utf-8")
    m = re.search(r'VERSION_NAME="([^"]+)"', build)
    ota_path = ROOT / "hosting/ota.json"
    if m and ota_path.exists():
        ota = json.loads(ota_path.read_text(encoding="utf-8"))
        if ota.get("version") != m.group(1):
            print(f"  NOTE ota.json version {ota.get('version')} != build.sh "
                  f"{m.group(1)} (expected while a version is unpublished)")

    print(f"registry: {len(reg['catalog'])} catalog, {len(open_pkgs)} open by default "
          f"({sum(1 for a in reg['catalog'] if a['open'])} catalog + "
          f"{len(reg['system_basic'])} system + {len(reg['extra_basic_open'])} extra), "
          f"closed by decision: {[c['name'] for c in reg['closed_by_decision']]}")
    print(f"sites: {len(default_hosts(reg))} default + {len(reg['sites']['infra'])} infra")
    if problems:
        for p in problems:
            print("ERROR:", p)
        sys.exit(1)
    if changed:
        print(("DRIFT (run gen-registry.py): " if CHECK else "updated: ")
              + ", ".join(changed))
        if CHECK:
            sys.exit(1)
    else:
        print("all generated files in sync with data/registry.json")


if __name__ == "__main__":
    main()
