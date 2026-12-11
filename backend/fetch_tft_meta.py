"""Build meta_data.json for the current TFT set.

Data sources (in order):
  1. Riot Data Dragon versions.json  -> live client patch (never hardcoded).
  2. Blitz TFT static JSON           -> Set-N catalog (units/traits/items/augments, en + vi).
  3. Riot Data Dragon TFT JSON       -> official icons/ids for units, traits and items.
  4. Riot Match API (optional) / META_STATS_URL (optional) -> real win/top4/pick rates.

When no ranked sample is available every statistic is 0.0 and isHeuristic=true:
no numbers are invented. The newest set is auto-detected by probing /setN/ endpoints.
"""

import json
import os
import re
import time
from collections import defaultdict
from datetime import datetime, timezone

import requests

BLITZ_BASE = "https://utils.iesdev.com/static/json/tftTest"
DDRAGON = "https://ddragon.leagueoflegends.com"
EXPLORE = "https://explore.communitydragon.org"
OUTPUT_PATH = os.path.join("data", "meta_data.json")

_HERE = os.path.dirname(os.path.abspath(__file__))
try:
    with open(os.path.join(_HERE, "augment_icons.json"), encoding="utf-8") as _f:
        AUGMENT_ICONS = json.load(_f)
except Exception:
    AUGMENT_ICONS = {}
SET_NAMES = {19: "Prismatic Tour", 18: "Enchanted Wilds", 17: "Space Gods",
             16: "Lore & Legends", 15: "K.O. Coliseum", 14: "Remix Rumble"}

sources = []


def note(name, status, detail=""):
    sources.append({"name": name, "status": status, "detail": detail})
    print(f"[{status.upper():7}] {name}: {detail}")


def http_json(url, timeout=30, attempts=3):
    for i in range(attempts):
        try:
            r = requests.get(url, timeout=timeout,
                             headers={"User-Agent": "TFTMetaCompanion/0.4"})
            r.raise_for_status()
            return r.json()
        except Exception as exc:
            if i == attempts - 1:
                print(f"  ! {url} -> {type(exc).__name__}: {str(exc)[:120]}")
                return None
            time.sleep(0.8 * (i + 1))
    return None


def latest_patch():
    versions = http_json(f"{DDRAGON}/api/versions.json", timeout=15)
    if not versions:
        return ""
    return str(versions[0])


def detect_set():
    """Probe set endpoints from newest to oldest; first populated one wins.

    A 404 is cheap and expected for future sets, so only real network errors
    stop the probe (after three in a row) instead of waiting 20s for each of
    the 21 endpoints.
    """
    network_errors = 0
    for number in range(30, 9, -1):
        url = f"{BLITZ_BASE}/set{number}/en_us/units"
        try:
            r = requests.get(url, timeout=20, headers={"User-Agent": "TFTMetaCompanion/0.4"})
            if r.status_code == 404:
                data, failed = {}, False
            else:
                r.raise_for_status()
                data, failed = r.json(), False
        except Exception:
            data, failed = None, True
        if isinstance(data, dict) and len(data) >= 40:
            return number
        if failed:
            network_errors += 1
            if network_errors >= 3:
                print("  ! Blitz không phản hồi, dừng dò set sớm")
                break
        else:
            network_errors = 0
    return 0


PLANNER_SOURCES = [
    "https://raw.communitydragon.org/latest/plugins/rcp-be-lol-game-data/global/default/v1/tftchampions-teamplanner.json",
    "https://raw.communitydragon.org/pbe/plugins/rcp-be-lol-game-data/global/default/v1/tftchampions-teamplanner.json",
]


def fetch_planner_meta(set_number):
    """Riot team-planner mapping (character_id -> 12-bit code) for the current set.

    Returns dict with setId/version/digits/codes, or {} when Riot has not
    published a mapping for this set yet (then no in-game code can be built).
    """
    set_id = f"TFTSet{set_number}"
    for url in PLANNER_SOURCES:
        data = http_json(url, timeout=30, attempts=1)
        if not isinstance(data, dict) or set_id not in data:
            continue
        rows = data[set_id]
        codes = {}
        for row in rows:
            cid = row.get("character_id") or ""
            code = row.get("team_planner_code")
            if cid and isinstance(code, int) and code > 0:
                codes.setdefault(cid, code)
        if len(codes) < 40:
            continue
        max_code = max(codes.values())
        if max_code >= 256:
            version, digits = "02", 3
        else:
            version, digits = "01", 2
        note("Team planner mapping", "ok",
             f"{set_id}: {len(codes)} champions, version {version}, {digits} hex digits")
        return {"setId": set_id, "version": version, "digits": digits, "codes": codes}
    note("Team planner mapping", "skipped",
         f"Riot chưa công bố mapping cho {set_id} (code sẽ tự có khi Riot phát hành)")
    return {}


def build_team_code(board_unit_ids, planner, unit_code_by_blitz_id):
    """In-game Team Planner code: version + 10 fixed slots + set id, or ''."""
    if not planner:
        return ""
    digits = planner["digits"]
    pad = "0" * digits
    parts = []
    seen = set()
    for uid in board_unit_ids:
        code = unit_code_by_blitz_id.get(uid)
        if code is None or code in seen:
            continue
        seen.add(code)
        parts.append(format(code, "02" + "x" if digits == 2 else "03x"))
        if len(parts) >= 10:
            break
    parts += [pad] * (10 - len(parts))
    return planner["version"] + "".join(parts) + planner["setId"]


def dd_icon(patch, group, full):
    if not full:
        return ""
    return f"{DDRAGON}/cdn/{patch}/img/tft-{group}/{full}"


def cdragon_base(set_number):
    """Pinned CDRagon TFT patch folder for this set (e.g. 19.1.0), else `latest`."""
    listing = http_json(f"{EXPLORE}/json/tft/", timeout=15, attempts=1) or []
    versions = [str(x.get("name", "")) for x in listing
                if isinstance(x, dict) and re.fullmatch(r"\d+\.\d+\.\d+", str(x.get("name", "")))]
    matching = [v for v in versions if v.startswith(f"{set_number}.")]
    if matching:
        return f"{EXPLORE}/tft/{sorted(matching, key=lambda v: [int(p) for p in v.split('.')])[-1]}"
    if f"{set_number}.1.0" in versions:
        return f"{EXPLORE}/tft/{set_number}.1.0"
    return f"{EXPLORE}/tft/latest"


UNIT_ID_OVERRIDES = {
    "DA_Ahri19": "DA_19_Ahri",
    "DA_SeraphineIndie19": "DA_Seraphine19_Indie",
}


def dd_unit_id(key, dd_units):
    if key in dd_units:
        return key
    if key in UNIT_ID_OVERRIDES and UNIT_ID_OVERRIDES[key] in dd_units:
        return UNIT_ID_OVERRIDES[key]
    m = re.match(r"^DA_(.+?)(\d+)$", key)
    if m:
        candidate = f"DA_{m.group(2)}_{m.group(1)}"
        if candidate in dd_units:
            return candidate
    return None


def strip_tags(text):
    return re.sub(r"<[^>]+>", "", text or "").replace("&nbsp;", " ").strip()


def build_catalog(set_number, patch):
    en = {}
    vi = {}
    for kind in ("units", "traits", "items", "augments"):
        en[kind] = http_json(f"{BLITZ_BASE}/set{set_number}/en_us/{kind}") or {}
        vi[kind] = http_json(f"{BLITZ_BASE}/set{set_number}/vi_vn/{kind}") or {}
    if not en["units"]:
        raise RuntimeError(f"Không tải được catalogue set {set_number}")
    ok_locales = sum(1 for k in en if en[k])
    note("Blitz TFT static JSON", "ok" if ok_locales == 4 else "partial",
         f"set {set_number}; en={[len(en[k]) for k in en]}, vi={[len(vi[k]) for k in vi]}")

    dd = {}
    for group, path in (("champion", "tft-champion.json"),
                        ("trait", "tft-trait.json"),
                        ("item", "tft-item.json")):
        payload = http_json(f"{DDRAGON}/cdn/{patch}/data/en_US/{path}", timeout=20) or {}
        dd[group] = payload.get("data", {})
    note("Riot Data Dragon TFT", "ok" if dd["champion"] else "failed",
         f"patch {patch}; champions={len(dd['champion'])}, traits={len(dd['trait'])}, items={len(dd['item'])}")

    planner = fetch_planner_meta(set_number)
    planner_codes = planner.get("codes", {}) if planner else {}
    if not planner_codes:
        # Fallback: Blitz units carry a `code` field with the same planner value.
        planner_codes = {k: int(v["code"]) for k, v in en["units"].items()
                         if isinstance(v.get("code"), int) and v["code"] > 0}
        if planner_codes:
            note("Team planner mapping (Blitz code)", "ok",
                 f"{len(planner_codes)} champions từ field code")
            planner = {"setId": f"TFTSet{set_number}", "version": "02" if max(planner_codes.values()) >= 256 else "01",
                       "digits": 3 if max(planner_codes.values()) >= 256 else 2, "codes": planner_codes}

    champions = []
    for key, unit in en["units"].items():
        if unit.get("cost", 0) < 1 or unit.get("cost", 0) > 7:
            continue
        # Blitz includes hero-augment override copies, not real extra champions.
        if re.search(r"heroaugment|_override", key, re.IGNORECASE):
            continue
        vi_unit = vi["units"].get(key, {})
        dd_id = dd_unit_id(key, dd["champion"])
        image = dd["champion"].get(dd_id, {}).get("image", {})
        icon = dd_icon(patch, "champion", image.get("full") or image.get("icon"))
        square = dd_icon(patch, "champion", image.get("icon") or image.get("full"))
        traits = list(dict.fromkeys(list(unit.get("origin") or []) + list(unit.get("class") or [])))
        role = str(unit.get("role", "")).upper()
        if "TANK" in role or "JUGGERNAUT" in role:
            mapped_role = "TANK"
        elif "CASTER" in role:
            mapped_role = "CASTER"
        elif "FIGHTER" in role or "SLAYER" in role or "MARKSMAN" in role:
            mapped_role = "CARRY"
        else:
            mapped_role = "Flexible"
        # Planner code: Riot mapping uses character_id; Data Dragon ids can differ
        # (e.g. DA_19_Ahri vs Blitz DA_Ahri19), so try every known alias.
        planner_code = 0
        for candidate in (key, dd_id or "", f"TFT{set_number}_{unit.get('name', '')}"):
            if candidate in planner_codes:
                planner_code = planner_codes[candidate]
                break
        if not planner_code and isinstance(unit.get("code"), int):
            planner_code = unit["code"]
        champions.append({
            "id": key,
            "nameVi": vi_unit.get("name") or unit.get("name") or key,
            "nameEn": unit.get("name") or key,
            "cost": int(unit["cost"]),
            "traits": traits,
            "icon": icon,
            "squareIcon": square,
            "plannerCode": planner_code,
            "role": mapped_role,
            "top4Rate": 0.0, "winRate": 0.0, "pickRate": 0.0, "avgPlace": 0.0,
            "sampleSize": 0, "isHeuristic": True,
        })

    traits = []
    for key, tr in en["traits"].items():
        vi_tr = vi["traits"].get(key, {})
        image = dd["trait"].get(key, {}).get("image", {})
        traits.append({
            "id": key,
            "nameVi": vi_tr.get("name") or tr.get("name") or key,
            "nameEn": tr.get("name") or key,
            "icon": dd_icon(patch, "trait", image.get("full")),
        })

    items = []
    cdn_root = cdragon_base(set_number)
    item_icon_fallbacks = {
        "DA_Artifact_SnipersFocus":
            "tft/plugins/gamefeatures/item_shared/content/item/artifact_snipersfocus/t_artifact_snipersfocus.png",
    }
    for key, item in en["items"].items():
        if item.get("kind") in ("consumable",):
            continue
        vi_item = vi["items"].get(key, {})
        image = dd["item"].get(key, {}).get("image", {})
        icon = dd_icon(patch, "item", image.get("full"))
        if not icon and key in item_icon_fallbacks:
            icon = cdn_root + "/" + item_icon_fallbacks[key]
        items.append({
            "id": key,
            "nameVi": vi_item.get("name") or item.get("name") or key,
            "nameEn": item.get("name") or key,
            "icon": icon,
            "components": [c for c in (item.get("buildsFrom") or []) if c in en["items"]],
            "isAugment": False,
        })

    augments = []
    cdn = cdn_root
    for tier_key, rank in (("tier1", "silver"), ("tier2", "gold"), ("tier3", "prismatic")):
        bucket = en["augments"].get(tier_key, {})
        for key, aug in bucket.items():
            vi_aug = vi["augments"].get(tier_key, {}).get(key, {})
            augments.append({
                "id": key,
                "nameVi": vi_aug.get("name") or aug.get("name") or key,
                "nameEn": aug.get("name") or key,
                "icon": (cdn + "/" + AUGMENT_ICONS[key]) if key in AUGMENT_ICONS else "",
                "rank": rank,
                "winRate": 0.0, "top4Rate": 0.0, "pickRate": 0.0, "avgPlace": 0.0,
                "tier": {"silver": "C", "gold": "B", "prismatic": "A"}[rank],
                "tierBasis": "heuristic (rank default, no ranked sample)",
                "sampleSize": 0, "isHeuristic": True,
            })
    return champions, traits, items, augments, planner


def pick_items(items, preferred):
    by_name = {i["nameEn"].lower(): i["id"] for i in items}
    result = []
    for name in preferred:
        found = by_name.get(name.lower())
        if found:
            result.append(found)
    if not result:
        result = [i["id"] for i in items if len(i["components"]) >= 2][:3]
    return result[:3]


def build_heuristic_comps(champions, traits, items):
    trait_names = {t["id"]: t["nameVi"] for t in traits}
    groups = defaultdict(list)
    for champ in champions:
        for trait in champ["traits"]:
            groups[trait].append(champ)
    ranked = sorted(((t, u) for t, u in groups.items() if len(u) >= 6),
                    key=lambda pair: (-len(pair[1]), -max(c["cost"] for c in pair[1])))[:8]

    ad_items = pick_items(items, ["Infinity Edge", "Last Whisper", "Giant Slayer", "Deathblade"])
    ap_items = pick_items(items, ["Jeweled Gauntlet", "Rabadon's Deathcap", "Spear of Shojin", "Nashor's Tooth"])
    tank_items = pick_items(items, ["Warmog's Armor", "Bramble Vest", "Gargoyle Stoneplate"])

    front_cols = [3, 2, 4, 1, 5, 0, 6]
    back_cols = [6, 5, 0, 1, 4, 2, 3]
    comps = []
    for idx, (trait_id, units) in enumerate(ranked):
        chosen = sorted(units, key=lambda c: (-c["cost"], c["nameEn"]))[:9]
        f_idx = b_idx = 0
        board = []
        carry_names = []
        for unit in chosen:
            is_carry = unit["cost"] >= 4 and len(carry_names) < 2
            if is_carry:
                carry_names.append(unit["nameVi"])
            is_tank = unit["cost"] <= 2
            if is_carry:
                built = ap_items if "CASTER" in str(unit["role"]) else ad_items
                flex = ap_items[:2] if built == ad_items else ad_items[:2]
            elif is_tank:
                built, flex = tank_items, ad_items[:2]
            else:
                built, flex = [], []
            if is_tank:
                row, col, f_idx = (0 if f_idx < 7 else 1), front_cols[f_idx % 7], f_idx + 1
            else:
                row, col, b_idx = (3 if b_idx < 7 else 2), back_cols[b_idx % 7], b_idx + 1
            board.append({
                "id": unit["id"], "name": unit["nameVi"], "cost": unit["cost"],
                "traits": unit["traits"], "row": row, "col": col,
                "isThreeStar": False, "isCarry": is_carry or is_tank,
                "items": built, "flexItems": flex,
            })
        tier = "S" if idx < 2 else ("A" if idx < 5 else "B")
        label = trait_names.get(trait_id, trait_id)
        comps.append({
            "id": f"auto_{idx}_{re.sub(r'[^a-z0-9]', '_', trait_id.lower())}",
            "name": f"{len(chosen)} {label} - {' & '.join(carry_names) or chosen[0]['nameVi']}",
            "tier": tier,
            "playstyle": "Fast 8 (Lên cấp 8 ở 4-2)",
            "top4Rate": 0.0, "winRate": 0.0, "avgPlace": 0.0, "pickRate": 0.0,
            "coreTraits": [f"{len(chosen)} {label}"],
            "augments": [],
            "carouselPriority": [items[0]["nameVi"] if items else ""],
            "earlyGameNote": f"Kích mốc {label} sớm để giữ máu; dồn đồ cho {' & '.join(carry_names) or 'chủ lực'}.",
            "board": board,
            "sampleSize": 0, "isHeuristic": True,
        })
    return comps


def build_profiles(champions, items):
    ad_items = pick_items(items, ["Infinity Edge", "Last Whisper", "Giant Slayer", "Deathblade"])
    ap_items = pick_items(items, ["Jeweled Gauntlet", "Rabadon's Deathcap", "Spear of Shojin", "Nashor's Tooth"])
    tank_items = pick_items(items, ["Warmog's Armor", "Bramble Vest", "Gargoyle Stoneplate"])
    profiles = []
    for champ in champions:
        role = str(champ["role"]).upper()
        if "TANK" in role:
            bis = tank_items
        elif "CASTER" in role:
            bis = ap_items
        else:
            bis = ad_items
        profiles.append({
            "championId": champ["id"],
            "championName": champ["nameEn"],
            "cost": champ["cost"],
            "traits": champ["traits"],
            "top4Rate": 0.0, "winRate": 0.0, "pickRate": 0.0, "avgPlace": 0.0,
            "bisItems": bis, "flexItems": [], "itemCombos": [],
            "sampleSize": 0, "isHeuristic": True,
        })
    return profiles


BLITZ_DATA = "https://data.v2.iesdev.com/api/v1/query_objects/prod/tft"
_PATCH_CACHE = {"value": ""}


def blitz_patch():
    if _PATCH_CACHE["value"]:
        return _PATCH_CACHE["value"]
    data = http_json(f"{BLITZ_DATA}/patch_info?patch_type=latest", timeout=20, attempts=2) or {}
    rows = data.get("data") or []
    _PATCH_CACHE["value"] = str(rows[0].get("patch", "")) if rows else ""
    return _PATCH_CACHE["value"]


def blitz_query(name):
    patch = blitz_patch()
    if not patch:
        return [], ""
    url = f"{BLITZ_DATA}/{name}?region=WORLD&rank=PLATINUM%2B&mode=RANKED&patch={patch}"
    if name == "analyzed_comps":
        url += "&portal=ALL"
    if name == "unit_stats":
        cols = "unit_api_name,tier,nb_games,pick_rate,avg_placement,top_4_percent,top_1_percent,top_items"
        url += f"&columns={cols}"
    payload = http_json(url, timeout=60, attempts=2) or {}
    return payload.get("data") or [], patch


def blitz_tier_letter(avg, top4):
    if avg <= 4.05 and top4 >= 55:
        return "S"
    if avg <= 4.40:
        return "A"
    if avg <= 4.70:
        return "B"
    return "C"


def playstyle_from(tags, raw):
    joined = " ".join(tags or [])
    m = re.search(r"roll_(\d)", joined)
    if m:
        label = f"Reroll cấp {m.group(1)}"
        if "hero_augment" in joined:
            label += " (Hero Augment)"
        return label
    m = re.search(r"fast_(\d+)", joined)
    if m:
        return f"Fast {m.group(1)}"
    return "Standard (linh hoạt theo lobby)"


def build_real_comps(raw_comps, champions_by_id, traits_by_id, items_by_id, augments_by_id):
    comps = []
    trio_by_unit = defaultdict(list)
    for raw in raw_comps:
        stats = raw.get("stats") or {}
        games = int(stats.get("nb_games") or 0)
        if games < 50:
            continue
        avg = float(stats.get("avg_placement") or 0)
        top4 = float(stats.get("top_4_percent") or 0) * 100
        win = float(stats.get("top_1_percent") or 0) * 100
        pick = float(stats.get("pick_rate") or 0) * 100
        positions = {p.get("unit_api_name"): p.get("board_position")
                     for p in (raw.get("units_positions") or [])}
        carries = set(raw.get("carry_units") or [])
        for us in (raw.get("units_stats") or []):
            uid = us.get("unit_api_name") or us.get("name")
            for trio in (us.get("item_trios") or [])[:3]:
                trio_by_unit[uid].append(trio)
        board = []
        used_cells = set()
        fallback_idx = 0
        for unit in (raw.get("units") or []):
            uid = unit.get("name")
            champ = champions_by_id.get(uid)
            if not champ:
                continue
            pos = positions.get(uid)
            if isinstance(pos, int) and 0 <= pos < 28:
                row, col = pos // 7, pos % 7
            else:
                front = champ["role"] == "TANK" or champ["cost"] <= 2
                row = 0 if front else 3
                col = [3, 2, 4, 1, 5, 0, 6][fallback_idx % 7]
                fallback_idx += 1
            while (row, col) in used_cells:
                col = (col + 1) % 7
                if col == 0:
                    row = min(3, row + 1)
            used_cells.add((row, col))
            unit_items = [i for i in (unit.get("items") or []) if i in items_by_id]
            flex = []
            for us in (raw.get("units_stats") or []):
                if (us.get("unit_api_name") or us.get("name")) == uid:
                    trios = us.get("item_trios") or []
                    if len(trios) > 1:
                        flex = [i for i in trios[1].get("item_api_names", []) if i in items_by_id][:3]
                    break
            board.append({
                "id": uid,
                "name": champ["nameVi"],
                "cost": champ["cost"],
                "traits": champ["traits"],
                "row": int(row), "col": int(col),
                "isThreeStar": float(unit.get("star_level") or 0) >= 2.75,
                "isCarry": uid in carries or bool(unit_items),
                "items": unit_items[:3],
                "flexItems": flex,
            })
        if len(board) < 5:
            continue
        trait_counts = defaultdict(int)
        for b in board:
            for t in b["traits"]:
                trait_counts[t] += 1
        core_traits = [f"{n} {traits_by_id[t]['nameVi']}" for t, n in
                       sorted(trait_counts.items(), key=lambda kv: -kv[1]) if n >= 2][:5]
        carry_names = [champions_by_id[c]["nameVi"] for c in (raw.get("carry_units") or [])
                       if c in champions_by_id][:2]
        lead_traits = [traits_by_id[t["trait_api_name"]]["nameVi"] for t in (raw.get("traits") or [])[:2]
                       if t.get("trait_api_name") in traits_by_id]
        comp_name = " - ".join(x for x in [" ".join(lead_traits), " & ".join(carry_names)] if x) \
            or (raw.get("name") or "Đội hình meta")
        early = []
        variations = raw.get("variations") or {}
        for stage in (variations.get("early") or [])[:1]:
            early = [u.get("name") for u in (stage.get("units") or [])]
        early_names = ", ".join(champions_by_id[u]["nameVi"] for u in early if u in champions_by_id)
        carousel = [items_by_id[c]["nameVi"] for c in (raw.get("carousel_priority") or [])
                    if c in items_by_id][:3]
        comps.append({
            "id": raw.get("comp_id") or re.sub(r"[^a-z0-9]", "_", (raw.get("name") or "comp").lower()),
            "name": comp_name,
            "tier": blitz_tier_letter(avg, top4),
            "playstyle": playstyle_from(raw.get("tags"), raw),
            "top4Rate": round(top4, 1),
            "winRate": round(win, 1),
            "avgPlace": round(avg, 2),
            "pickRate": round(pick, 2),
            "coreTraits": core_traits,
            "augments": [augments_by_id[a]["nameVi"] for a in (raw.get("augments") or []) if a in augments_by_id],
            "carouselPriority": carousel,
            "earlyGameNote": (f"Khung đầu trận: {early_names}. " if early_names else "")
                             + f"Dựa trên {games:,} trận Platinum+ (Blitz analyzed comps).",
            "board": board,
            "sampleSize": games,
            "isHeuristic": False,
        })
    comps.sort(key=lambda c: (c["avgPlace"], -c["top4Rate"]))
    return comps, trio_by_unit


def enrich_from_blitz(payload, raw_comps):
    """Overwrite heuristic zeros with Blitz Platinum+ stats. Returns total boards."""
    champions = {c["id"]: c for c in payload["champions"]}
    items = {i["id"]: i for i in payload["items"] if i["components"]}
    unit_rows, _ = blitz_query("unit_stats")
    total_boards = 0
    for row in unit_rows:
        champ = champions.get(row.get("unit_api_name", ""))
        if not champ:
            continue
        games = int(row.get("nb_games") or 0)
        champ.update({
            "top4Rate": round(float(row.get("top_4_percent") or 0) * 100, 1),
            "winRate": round(float(row.get("top_1_percent") or 0) * 100, 1),
            "pickRate": round(float(row.get("pick_rate") or 0) * 100, 2),
            "avgPlace": round(float(row.get("avg_placement") or 0), 2),
            "sampleSize": games, "isHeuristic": False,
        })
        total_boards = max(total_boards, games)
    for profile in payload["championItemProfiles"]:
        champ = champions.get(profile["championId"])
        row = next((r for r in unit_rows if r.get("unit_api_name") == profile["championId"]), None)
        if champ:
            for key in ("top4Rate", "winRate", "pickRate", "avgPlace"):
                profile[key] = champ[key]
            profile["sampleSize"] = champ["sampleSize"]
            profile["isHeuristic"] = False
        if row:
            top = [i for i in (row.get("top_items") or []) if i in items]
            profile["bisItems"] = top[:3]
            profile["flexItems"] = top[3:6]
    # Augment stats (Blitz tier 1..5 -> S..D, games -> pick rate estimate).
    aug_rows, _ = blitz_query("augments_stats")
    aug_by_id = {a["id"]: a for a in payload["augments"]}
    aug_games = {r.get("augment_api_name"): int(r.get("nb_games") or 0) for r in aug_rows}
    aug_boards = sum(aug_games.values()) / 3 if aug_games else 0
    tier_map = {1: "S", 2: "A", 3: "B", 4: "C", 5: "D"}
    for aug in payload["augments"]:
        games = aug_games.get(aug["id"], 0)
        row = next((r for r in aug_rows if r.get("augment_api_name") == aug["id"]), None)
        if row:
            aug["tier"] = tier_map.get(int(row.get("tier") or 3), "B")
            aug["tierBasis"] = "Blitz augments_stats tier (Platinum+)"
            aug["sampleSize"] = games
            aug["pickRate"] = round(games / aug_boards * 100, 2) if aug_boards else 0.0
            aug["isHeuristic"] = False
    # Comp-level win/top4/avg for augments that appear in analyzed comps.
    by_aug = defaultdict(list)
    for comp in payload["teamComps"]:
        for aug_name in comp.get("augments") or []:
            by_aug[aug_name].append(comp)
    for aug in payload["augments"]:
        matched = by_aug.get(aug["nameVi"]) or []
        if matched:
            weights = [c["sampleSize"] for c in matched]
            total = sum(weights) or 1
            aug["avgPlace"] = round(sum(c["avgPlace"] * w for c, w in zip(matched, weights)) / total, 2)
            aug["top4Rate"] = round(sum(c["top4Rate"] * w for c, w in zip(matched, weights)) / total, 1)
            aug["winRate"] = round(sum(c["winRate"] * w for c, w in zip(matched, weights)) / total, 1)
            aug["isHeuristic"] = False
    return total_boards


def validate_riot_key():
    api_key = os.environ.get("RIOT_API_KEY", "").strip()
    if not api_key:
        note("Riot API", "skipped", "RIOT_API_KEY chưa được cấu hình (dùng Blitz stats)")
        return
    try:
        r = requests.get("https://vn2.api.riotgames.com/tft/league/v1/challenger",
                         headers={"X-Riot-Token": api_key}, timeout=15)
        if r.status_code == 200:
            note("Riot API", "ok", "key hợp lệ; stats chính vẫn lấy từ Blitz để ổn định hằng ngày")
        else:
            note("Riot API", "failed",
                 f"HTTP {r.status_code} - key hết hạn/sai (dev key hết hạn sau 24h), hãy tạo key mới")
    except Exception as exc:
        note("Riot API", "failed", f"{type(exc).__name__}: {str(exc)[:100]}")


def apply_optional_stats(payload):
    validate_riot_key()
    stats_url = os.environ.get("META_STATS_URL", "").strip()
    if not stats_url:
        note("META_STATS_URL", "skipped", "chưa được cấu hình")
        return
    records = http_json(stats_url, timeout=20, attempts=2)
    if not isinstance(records, list):
        note("META_STATS_URL", "failed", "JSON không phải danh sách bản ghi")
        return
    champions = {c["id"]: c for c in payload["champions"]}
    augments = {a["id"]: a for a in payload["augments"]}
    changed = 0
    for rec in records:
        if not isinstance(rec, dict):
            continue
        target = champions.get(rec.get("championId")) or augments.get(rec.get("augmentId"))
        if target is None:
            continue
        for key in ("winRate", "top4Rate", "pickRate", "avgPlace"):
            if not isinstance(rec.get(key), (int, float)):
                continue
            value = float(rec[key])
            if key == "avgPlace":
                if not (1.0 <= value <= 8.0):
                    continue
                target[key] = round(value, 2)
            else:
                target[key] = round(max(0.0, min(100.0, value)), 2)
            target["isHeuristic"] = False
        changed += 1
    note("META_STATS_URL", "ok" if changed else "failed", f"{changed} bản ghi áp dụng")


def main():
    patch = latest_patch()
    set_number = detect_set()
    if not patch or not set_number:
        raise RuntimeError(f"Không xác định được patch/set (patch={patch!r}, set={set_number})")
    note("Patch lookup", "ok", f"Data Dragon {patch}; TFT set {set_number} tự phát hiện")

    champions, traits, items, augments, planner = build_catalog(set_number, patch)
    profiles = build_profiles(champions, items)
    unit_code_by_blitz_id = {c["id"]: c["plannerCode"] for c in champions if c.get("plannerCode")}

    champions_by_id = {c["id"]: c for c in champions}
    traits_by_id = {t["id"]: t for t in traits}
    items_by_id = {i["id"]: i for i in items}
    augments_by_id = {a["id"]: a for a in augments}

    raw_comps, bpatch = blitz_query("analyzed_comps")
    comps = []
    sample_size = 0
    if raw_comps:
        comps, trio_by_unit = build_real_comps(raw_comps, champions_by_id, traits_by_id,
                                               items_by_id, augments_by_id)
        sample_size = sum(c["sampleSize"] for c in comps)
        note("Blitz analyzed comps", "ok" if comps else "failed",
             f"patch {bpatch}, {len(comps)} comps, {sample_size:,} boards Platinum+ WORLD")
        # Real item trios (best avg placement) per champion from comp data.
        for profile in profiles:
            trios = trio_by_unit.get(profile["championId"]) or []
            combos = []
            for trio in trios:
                trio_items = [i for i in trio.get("item_api_names", []) if i in items_by_id]
                if len(trio_items) < 2:
                    continue
                combos.append({
                    "items": trio_items[:3],
                    "winRate": round(float(trio.get("top_1_percent") or 0) * 100, 1),
                    "pickRate": 0.0,
                    "games": int(trio.get("nb_boards") or 0),
                    "_avg": float(trio.get("avg_placement") or 9),
                })
            combos.sort(key=lambda c: c["_avg"])
            seen = set()
            uniq = []
            for combo in combos:
                key = tuple(sorted(combo["items"]))
                if key in seen:
                    continue
                seen.add(key)
                combo.pop("_avg", None)
                uniq.append(combo)
            if uniq:
                profile["itemCombos"] = uniq[:3]
                profile["bisItems"] = uniq[0]["items"]
    if not comps:
        comps = build_heuristic_comps(champions, traits, items)
        note("Heuristic comps", "partial", "Blitz comps không tải được, dùng đội hình tổng hợp từ catalogue")

    for comp in comps:
        comp["teamCode"] = build_team_code([u["id"] for u in comp["board"]], planner, unit_code_by_blitz_id)

    payload = {
        "schemaVersion": 2,
        "updatedAt": datetime.now(timezone.utc).isoformat(),
        "patch": patch,
        "tftPatch": f"{set_number}.1",
        "setNumber": set_number,
        "setName": f"Set {set_number} ({SET_NAMES.get(set_number, 'TFT')})",
        "locale": "vi_vn",
        "source": (f"Blitz analyzed comps Platinum+ (patch {bpatch}) + catalogue set {set_number} + Riot Data Dragon {patch}"
                   if comps and comps[0].get("isHeuristic") is False else
                   f"Blitz TFT set {set_number} + Riot Data Dragon {patch} (catalogue heuristic)"),
        "sources": sources,
        "sampleSize": sample_size,
        "statBasis": "Blitz Platinum+ analyzed comps" if sample_size else "heuristic (no ranked sample)",
        "champions": champions,
        "traits": traits,
        "items": items,
        "augments": augments,
        "teamComps": comps,
        "championItemProfiles": profiles,
        "planner": {
            "setId": planner.get("setId", f"TFTSet{set_number}") if planner else f"TFTSet{set_number}",
            "version": planner.get("version", "") if planner else "",
            "digits": planner.get("digits", 0) if planner else 0,
            "available": bool(planner),
        },
    }
    if sample_size:
        enrich_from_blitz(payload, raw_comps)
    apply_optional_stats(payload)

    os.makedirs("data", exist_ok=True)
    tmp = OUTPUT_PATH + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)
    with open(tmp, encoding="utf-8") as check:  # validate before replace
        json.load(check)
    os.replace(tmp, OUTPUT_PATH)
    print(f"Saved {OUTPUT_PATH}: set {set_number}, {len(champions)} champions, "
          f"{len(traits)} traits, {len(items)} items, {len(augments)} augments, "
          f"{len(comps)} comps, {len(profiles)} profiles")


if __name__ == "__main__":
    main()
