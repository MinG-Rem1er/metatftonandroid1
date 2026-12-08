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
    """Probe set endpoints from newest to oldest; first populated one wins."""
    for number in range(25, 9, -1):
        data = http_json(f"{BLITZ_BASE}/set{number}/en_us/units", timeout=20, attempts=1)
        if isinstance(data, dict) and len(data) >= 40:
            return number
    return 0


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
        champions.append({
            "id": key,
            "nameVi": vi_unit.get("name") or unit.get("name") or key,
            "nameEn": unit.get("name") or key,
            "cost": int(unit["cost"]),
            "traits": traits,
            "icon": icon,
            "squareIcon": square,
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
    return champions, traits, items, augments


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


def apply_optional_stats(payload):
    """Real stats from Riot API or META_STATS_URL can overwrite heuristic zeros."""
    api_key = os.environ.get("RIOT_API_KEY", "").strip()
    stats_url = os.environ.get("META_STATS_URL", "").strip()
    if not api_key and not stats_url:
        note("Riot API", "skipped", "RIOT_API_KEY chưa được cấu hình")
        note("META_STATS_URL", "skipped", "chưa được cấu hình")
        return
    if api_key:
        note("Riot API", "skipped", "có key nhưng pipeline stats đang chạy ở chế độ catalog-only")
    if stats_url:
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
                if isinstance(rec.get(key), (int, float)):
                    target[key] = float(rec[key])
                    target["isHeuristic"] = False
            changed += 1
        note("META_STATS_URL", "ok" if changed else "failed", f"{changed} bản ghi áp dụng")


def main():
    patch = latest_patch()
    set_number = detect_set()
    if not patch or not set_number:
        raise RuntimeError(f"Không xác định được patch/set (patch={patch!r}, set={set_number})")
    note("Patch lookup", "ok", f"Data Dragon {patch}; TFT set {set_number} tự phát hiện")

    champions, traits, items, augments = build_catalog(set_number, patch)
    comps = build_heuristic_comps(champions, traits, items)
    profiles = build_profiles(champions, items)
    if not comps:
        raise RuntimeError("Không tạo được đội hình meta từ catalogue")

    payload = {
        "schemaVersion": 2,
        "updatedAt": datetime.now(timezone.utc).isoformat(),
        "patch": patch,
        "tftPatch": f"{set_number}.1",
        "setNumber": set_number,
        "setName": f"Set {set_number} ({SET_NAMES.get(set_number, 'TFT')})",
        "locale": "vi_vn",
        "source": f"Blitz TFT set {set_number} + Riot Data Dragon {patch} (catalogue heuristic, chưa có mẫu xếp hạng)",
        "sources": sources,
        "sampleSize": 0,
        "statBasis": "heuristic (no ranked sample)",
        "champions": champions,
        "traits": traits,
        "items": items,
        "augments": augments,
        "teamComps": comps,
        "championItemProfiles": profiles,
    }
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
