#!/usr/bin/env python3
"""Build a versioned, honestly-labelled TFT meta payload (schema v2).

Fallback chain for statistics:
  1. Riot TFT Match API (when RIOT_API_KEY is configured)
  2. META_STATS_URL (a JSON list of community stat records)
  3. CommunityDragon catalogue-only heuristic - explicitly labelled and with
     zero winRate / pickRate / avgPlace / sampleSize so no numbers are invented.

The script never stores tokens. Network failures are reported per source and
never abort the whole run.
"""

from __future__ import annotations

import json
import os
import re
import tempfile
import time
from collections import Counter, defaultdict
from datetime import datetime, timezone

import requests

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUTPUT_PATH = os.path.join(BASE_DIR, "data", "meta_data.json")

VERSIONS_URL = "https://ddragon.leagueoflegends.com/api/versions.json"
CDRAGON_URLS = {
    "vi_vn": "https://raw.communitydragon.org/latest/cdragon/tft/vi_vn.json",
    "en_us": "https://raw.communitydragon.org/latest/cdragon/tft/en_us.json",
}

# Mutators that are not a normal ranked set.
BAD_MUTATOR_TOKENS = (
    "turbo", "pairs", "pve", "tutorial", "event", "revival", "evolved",
    "stage2", "choncc", "macao", "carousel", "training", "dummy", "ct",
)
# Non-champion entries that appear in setData with a cost attached.
PVE_NAME_TOKENS = (
    "training", "dummy", "crab", "slime", "golem", "armory", "chest",
    "tome", "spider", "fakeunit", "enemy_", "tracker",
)
HEURISTIC_LABEL = "CommunityDragon heuristic (no ranked sample)"

# Canonical item ids are stable across sets; only ids present in the catalogue
# are ever emitted.
CANONICAL_ITEM_IDS = (
    "TFT_Item_InfinityEdge",
    "TFT_Item_JeweledGauntlet",
    "TFT_Item_RabadonsDeathcap",
    "TFT_Item_GiantsSlayerGreatsword",
    "TFT_Item_SpearOfShojin",
    "TFT_Item_BlueBuff",
    "TFT_Item_WarmogsArmor",
    "TFT_Item_Redemption",
    "TFT_Item_ThiefsGloves",
)


class FetchError(Exception):
    """A network source failed; safe to display (never contains tokens)."""


def log(message: str) -> None:
    print(message, flush=True)


# --------------------------------------------------------------------------- #
# Network helpers
# --------------------------------------------------------------------------- #
def request_json(url, label, headers=None, timeout=25, retries=3):
    """GET JSON with timeout, backoff and token-free error messages."""
    last = "unknown error"
    for attempt in range(1, retries + 1):
        try:
            response = requests.get(url, headers=headers, timeout=timeout)
        except requests.RequestException as exc:
            last = f"network error ({type(exc).__name__})"
        else:
            code = response.status_code
            if code in (401, 403):
                raise FetchError(f"{label}: HTTP {code} (unauthorized)")
            if code == 404:
                raise FetchError(f"{label}: HTTP 404")
            if code >= 500:
                last = f"HTTP {code}"
            elif code >= 400:
                raise FetchError(f"{label}: HTTP {code}")
            else:
                try:
                    return response.json()
                except ValueError:
                    raise FetchError(f"{label}: invalid JSON response")
        if attempt < retries:
            time.sleep(min(2 ** (attempt - 1), 8))
    raise FetchError(f"{label}: {last} (after {retries} attempts)")


def set_source(sources, name, status, detail):
    sources[name] = {"name": name, "status": status, "detail": detail}
    log(f"[{status}] {name}: {detail}")


def fetch_with_retries(url, label, timeout=60, retries=3):
    return request_json(url, label, timeout=timeout, retries=retries)


# --------------------------------------------------------------------------- #
# Set selection and catalogue construction
# --------------------------------------------------------------------------- #
def normalize(value) -> str:
    return re.sub(r"\s+", " ", str(value or "").strip().lower())


def plain_set_number(mutator) -> int | None:
    match = re.fullmatch(r"TFTSet(\d+)", str(mutator or ""), re.IGNORECASE)
    return int(match.group(1)) if match else None


def is_bad_mutator(mutator) -> bool:
    text = normalize(mutator)
    if not text:
        return True
    if plain_set_number(mutator) is None:
        return True
    return any(token in text for token in BAD_MUTATOR_TOKENS)


def display_matches_number(name, number) -> bool:
    """Reject the misleading TFTSet18 -> display 'Set10' style entries."""
    return bool(re.fullmatch(rf"set\s*0*{number}", normalize(name)))


def select_normal_set(raws):
    """Pick the highest numbered plain TFTSetN whose display name matches SetN."""
    candidates = {}
    for locale, raw in raws.items():
        for entry in raw.get("setData", []) if isinstance(raw, dict) else []:
            mutator = entry.get("mutator")
            number = plain_set_number(mutator)
            if number is None or is_bad_mutator(mutator):
                continue
            if not display_matches_number(entry.get("name"), number):
                continue
            chosen = candidates.setdefault(mutator, {"number": number, "sets": {}})
            chosen["sets"][locale] = entry

    if not candidates:
        raise FetchError("no normal ranked TFTSetN with a matching display name")
    best = max(
        candidates.values(),
        key=lambda item: (item["number"], len(item["sets"]), len(item["sets"].get("en_us", {}).get("champions", []))),
    )
    return best["number"], best["sets"]


def derive_role(raw_role) -> str:
    role = str(raw_role or "")
    if "Tank" in role:
        return "Tank"
    if "Caster" in role or "Reaper" in role:
        return "Caster"
    if "Carry" in role or "Specialist" in role:
        return "Carry"
    if "Fighter" in role:
        return "Fighter"
    return "Flexible"


def detect_augment_rank(api_name, icon, name_en) -> str:
    text = normalize(f"{api_name} {icon} {name_en}")
    if "silver" in text:
        return "silver"
    if "prismatic" in text:
        return "prismatic"
    if "gold" in text:
        return "gold"
    # CommunityDragon encodes rank as I / II / III in apiName or icon.
    if re.search(r"(?:^|[^a-z])(iii|[34])(?:[^a-z]|$)", text):
        return "prismatic"
    if re.search(r"(?:^|[^a-z])(ii|2)(?:[^a-z]|$)", text):
        return "gold"
    if re.search(r"(?:^|[^a-z])(i|1)(?:[^a-z]|$)", text):
        return "silver"
    return "gold"


def build_catalog(raws, set_number, sets_by_locale):
    vi_set = sets_by_locale.get("vi_vn") or sets_by_locale.get("en_us") or {}
    en_set = sets_by_locale.get("en_us") or vi_set

    item_meta = {"vi_vn": {}, "en_us": {}}
    for locale, raw in raws.items():
        for item in raw.get("items", []) if isinstance(raw, dict) else []:
            api_name = item.get("apiName")
            if api_name:
                item_meta[locale][api_name] = item

    traits_by_api = {}
    trait_lookup = {}
    for locale, set_data in (("vi_vn", vi_set), ("en_us", en_set)):
        for trait in set_data.get("traits", []):
            api_name = trait.get("apiName")
            if not api_name:
                continue
            slot = traits_by_api.setdefault(api_name, {})
            slot[locale] = trait
            trait_lookup.setdefault(normalize(api_name), api_name)
            if trait.get("name"):
                trait_lookup.setdefault(normalize(trait["name"]), api_name)

    champions = []
    champion_lookup = {}
    vi_champs = {c.get("apiName"): c for c in vi_set.get("champions", []) if c.get("apiName")}
    en_champs = {c.get("apiName"): c for c in en_set.get("champions", []) if c.get("apiName")}
    for api_name, vi_champ in vi_champs.items():
        cost = int(vi_champ.get("cost") or 0)
        name_vi = str(vi_champ.get("name") or api_name)
        if not 1 <= cost <= 5:
            continue
        if any(token in normalize(api_name) or token in normalize(name_vi) for token in PVE_NAME_TOKENS):
            continue
        trait_ids = []
        for display_name in vi_champ.get("traits", []):
            trait_id = trait_lookup.get(normalize(display_name))
            if trait_id and trait_id not in trait_ids:
                trait_ids.append(trait_id)
        if not trait_ids:
            continue
        en_champ = en_champs.get(api_name, {})
        name_en = str(en_champ.get("name") or name_vi)
        role = derive_role(vi_champ.get("role") or en_champ.get("role"))
        champions.append({
            "id": api_name,
            "nameVi": name_vi,
            "nameEn": name_en,
            "cost": cost,
            "traits": trait_ids,
            "icon": vi_champ.get("icon") or "",
            "squareIcon": vi_champ.get("squareIcon") or vi_champ.get("icon") or "",
            "role": role,
        })
        champion_lookup.setdefault(normalize(api_name), api_name)
        champion_lookup.setdefault(normalize(name_vi), api_name)
        champion_lookup.setdefault(normalize(name_en), api_name)
    champions.sort(key=lambda c: (-c["cost"], normalize(c["nameVi"])))

    traits = []
    for api_name, slot in traits_by_api.items():
        vi_trait = slot.get("vi_vn") or {}
        en_trait = slot.get("en_us") or {}
        name_vi = vi_trait.get("name") or en_trait.get("name") or api_name
        name_en = en_trait.get("name") or name_vi
        if any(token in normalize(api_name) for token in ("unique", "dummy", "tutorial")):
            continue
        traits.append({
            "id": api_name,
            "nameVi": name_vi,
            "nameEn": name_en,
            "icon": vi_trait.get("icon") or en_trait.get("icon") or "",
        })
    traits.sort(key=lambda t: normalize(t["nameVi"]))

    # Only completed items that belong to this set plus their components.
    set_item_ids = list(dict.fromkeys(
        list(en_set.get("items", [])) + list(vi_set.get("items", []))
    ))
    completed_ids = []
    component_ids = []
    for api_name in set_item_ids:
        meta = item_meta["en_us"].get(api_name) or item_meta["vi_vn"].get(api_name) or {}
        composition = meta.get("composition") or []
        if len(composition) == 2 and not meta.get("isAugment"):
            completed_ids.append(api_name)
            for part in composition:
                if part not in component_ids:
                    component_ids.append(part)

    items = []
    item_lookup = {}
    for api_name in dict.fromkeys(completed_ids + component_ids):
        vi_item = item_meta["vi_vn"].get(api_name) or {}
        en_item = item_meta["en_us"].get(api_name) or vi_item
        name_vi = str(vi_item.get("name") or "")
        name_en = str(en_item.get("name") or "")
        if not name_vi or not name_en or "@" in name_vi or "@" in name_en:
            continue
        components = [part for part in (en_item.get("composition") or vi_item.get("composition") or [])]
        items.append({
            "id": api_name,
            "nameVi": name_vi,
            "nameEn": name_en,
            "icon": vi_item.get("icon") or en_item.get("icon") or "",
            "components": components,
            "isAugment": False,
        })
        item_lookup.setdefault(normalize(api_name), api_name)
        item_lookup.setdefault(normalize(name_vi), api_name)
        item_lookup.setdefault(normalize(name_en), api_name)
    items.sort(key=lambda i: normalize(i["nameVi"]))

    augment_ids = list(dict.fromkeys(
        list(en_set.get("augments", [])) + list(vi_set.get("augments", []))
    ))
    augments = []
    augment_lookup = {}
    for api_name in augment_ids:
        vi_item = item_meta["vi_vn"].get(api_name) or {}
        en_item = item_meta["en_us"].get(api_name) or vi_item
        name_vi = str(vi_item.get("name") or "")
        name_en = str(en_item.get("name") or name_vi)
        if not name_vi or not name_en:
            continue
        icon = vi_item.get("icon") or en_item.get("icon") or ""
        rank = detect_augment_rank(api_name, icon, name_en)
        augments.append({
            "id": api_name,
            "nameVi": name_vi,
            "nameEn": name_en,
            "icon": icon,
            "rank": rank,
            "winRate": 0.0,
            "top4Rate": 0.0,
            "pickRate": 0.0,
            "avgPlace": 0.0,
            "tier": "D",
            "sampleSize": 0,
            "isHeuristic": True,
            "tierBasis": "heuristic (rank default, no ranked sample)",
        })
        augment_lookup.setdefault(normalize(api_name), api_name)
        augment_lookup.setdefault(normalize(name_vi), api_name)
        augment_lookup.setdefault(normalize(name_en), api_name)
    augments.sort(key=lambda a: normalize(a["nameVi"]))

    return {
        "setNumber": set_number,
        "setName": str(en_set.get("name") or vi_set.get("name") or f"Set{set_number}"),
        "champions": champions,
        "championLookup": champion_lookup,
        "traits": traits,
        "traitLookup": trait_lookup,
        "items": items,
        "itemLookup": item_lookup,
        "augments": augments,
        "augmentLookup": augment_lookup,
        "traitViNames": {t["id"]: t["nameVi"] for t in traits},
        "traitEnNames": {t["id"]: t["nameEn"] for t in traits},
        "itemViNames": {i["id"]: i["nameVi"] for i in items},
        "augmentViNames": {a["id"]: a["nameVi"] for a in augments},
        "championById": {c["id"]: c for c in champions},
    }


# --------------------------------------------------------------------------- #
# Riot match aggregation
# --------------------------------------------------------------------------- #
def riot_get(url, headers, label, retries=3):
    return request_json(url, label, headers=headers, timeout=15, retries=retries)


def fetch_riot_matches(api_key, region, routing, sources):
    headers = {"X-Riot-Token": api_key}
    entries = []
    for tier in ("challenger", "grandmaster"):
        url = f"https://{region}.api.riotgames.com/tft/league/v1/{tier}"
        try:
            data = riot_get(url, headers, f"Riot API {tier}")
        except FetchError as exc:
            log(f"warn: {exc}")
            continue
        tier_entries = sorted(
            data.get("entries", []), key=lambda e: e.get("leaguePoints", 0), reverse=True
        )
        entries.extend(tier_entries)
        if len(entries) >= 20:
            break

    puuids = []
    for entry in entries[:20]:
        puuid = entry.get("puuid")
        if not puuid and entry.get("summonerId"):
            url = f"https://{region}.api.riotgames.com/tft/summoner/v1/summoners/{entry['summonerId']}"
            try:
                puuid = riot_get(url, headers, "Riot API summoner", retries=2).get("puuid")
            except FetchError as exc:
                log(f"warn: {exc}")
        if puuid:
            puuids.append(puuid)
        time.sleep(0.1)

    match_ids = []
    for puuid in puuids:
        url = (
            f"https://{routing}.api.riotgames.com/tft/match/v1/matches/by-puuid/"
            f"{puuid}/ids?count=5"
        )
        try:
            ids = riot_get(url, headers, "Riot API match ids", retries=2)
        except FetchError as exc:
            log(f"warn: {exc}")
            continue
        if isinstance(ids, list):
            for match_id in ids:
                if match_id not in match_ids:
                    match_ids.append(match_id)
        time.sleep(0.1)

    matches = []
    for match_id in match_ids[:50]:
        url = f"https://{routing}.api.riotgames.com/tft/match/v1/matches/{match_id}"
        try:
            matches.append(riot_get(url, headers, "Riot API match detail", retries=2))
        except FetchError as exc:
            log(f"warn: {exc}")
        time.sleep(0.1)
    return matches


def new_bucket():
    return {
        "games": 0,
        "top4": 0,
        "wins": 0,
        "placements": [],
        "items": Counter(),
        "combos": Counter(),
        "combo_wins": Counter(),
        "augments": Counter(),
        "traits": Counter(),
        "units": Counter(),
        "star3": Counter(),
        "unit_items": defaultdict(Counter),
    }


def resolve_id(raw, lookup):
    key = normalize(raw)
    if not key:
        return None
    return lookup.get(key)


def aggregate_matches(matches, catalog):
    champions = defaultdict(new_bucket)
    augments = defaultdict(new_bucket)
    comps = defaultdict(new_bucket)
    participants = 0

    for match in matches:
        for participant in match.get("info", {}).get("participants", []):
            participants += 1
            placement = int(participant.get("placement") or 8)
            top4 = 1 if placement <= 4 else 0
            win = 1 if placement == 1 else 0

            active_traits = []
            for trait in participant.get("traits", []):
                trait_id = resolve_id(trait.get("name"), catalog["traitLookup"])
                if trait_id and int(trait.get("num_units") or 0) >= 2:
                    active_traits.append((trait_id, int(trait.get("num_units") or 0)))
            active_traits.sort(key=lambda pair: pair[1], reverse=True)

            valid_units = []
            for unit in participant.get("units", []):
                champion_id = resolve_id(unit.get("character_id"), catalog["championLookup"])
                if not champion_id:
                    continue
                raw_items = unit.get("itemNames") or []
                item_ids = []
                for raw_item in raw_items:
                    item_id = resolve_id(raw_item, catalog["itemLookup"])
                    if item_id and item_id not in item_ids:
                        item_ids.append(item_id)
                valid_units.append((champion_id, int(unit.get("tier") or 1), item_ids))

                bucket = champions[champion_id]
                bucket["games"] += 1
                bucket["top4"] += top4
                bucket["wins"] += win
                bucket["placements"].append(placement)
                for item_id in item_ids:
                    bucket["items"][item_id] += 1
                if len(item_ids) == 3:
                    combo = tuple(sorted(item_ids))
                    bucket["combos"][combo] += 1
                    bucket["combo_wins"][combo] += win

            for raw_augment in participant.get("augments", []):
                augment_id = resolve_id(raw_augment, catalog["augmentLookup"])
                if not augment_id:
                    continue
                bucket = augments[augment_id]
                bucket["games"] += 1
                bucket["top4"] += top4
                bucket["wins"] += win
                bucket["placements"].append(placement)

            if len(valid_units) < 6 or not active_traits:
                continue
            lead_trait, lead_count = active_traits[0]
            carry = max(valid_units, key=lambda unit: (len(unit[2]), catalog["championById"][unit[0]]["cost"]))
            key = f"{lead_trait}_{lead_count}_{carry[0]}"
            bucket = comps[key]
            bucket["games"] += 1
            bucket["top4"] += top4
            bucket["wins"] += win
            bucket["placements"].append(placement)
            for trait_id, count in active_traits[:4]:
                bucket["traits"][trait_id] = max(bucket["traits"][trait_id], count)
            for raw_augment in participant.get("augments", []):
                augment_id = resolve_id(raw_augment, catalog["augmentLookup"])
                if augment_id:
                    bucket["augments"][augment_id] += 1
            for champion_id, star, item_ids in valid_units:
                bucket["units"][champion_id] += 1
                if star >= 3:
                    bucket["star3"][champion_id] += 1
                for item_id in item_ids:
                    bucket["unit_items"][champion_id][item_id] += 1

    return {"champions": champions, "augments": augments, "comps": comps, "participants": participants}


def pct(part, total):
    return round(100.0 * part / total, 1) if total else 0.0


def avg(values):
    return round(sum(values) / len(values), 2) if values else 0.0


def canonical_item_names(catalog, limit=3):
    names = catalog["itemViNames"]
    result = [names[item_id] for item_id in CANONICAL_ITEM_IDS if item_id in names]
    return result[:limit]


def build_board(unit_ids, catalog, star3=None, unit_items=None, limit=8):
    front_cols = [3, 2, 4, 1, 5, 0, 6]
    back_cols = [6, 5, 0, 1, 4, 2, 3]
    star3 = star3 or {}
    unit_items = unit_items or {}
    board = []
    front_index = 0
    back_index = 0
    for champion_id in unit_ids[:limit]:
        champ = catalog["championById"].get(champion_id)
        if not champ:
            continue
        items = [item_id for item_id, _ in unit_items.get(champion_id, Counter()).most_common(3)]
        flex = [
            item_id for item_id, _ in unit_items.get(champion_id, Counter()).most_common(5)
            if item_id not in items
        ][:2]
        is_tank = champ["role"] == "Tank"
        if is_tank or champ["cost"] <= 2:
            row = 0 if front_index < 7 else 1
            col = front_cols[front_index % 7]
            front_index += 1
        else:
            row = 3 if back_index < 7 else 2
            col = back_cols[back_index % 7]
            back_index += 1
        board.append({
            "id": champion_id,
            "name": champ["nameVi"],
            "cost": champ["cost"],
            "traits": champ["traits"],
            "row": row,
            "col": col,
            "isThreeStar": bool(star3.get(champion_id)),
            "isCarry": bool(items) or champ["role"] in ("Carry", "Caster"),
            "items": items,
            "flexItems": flex,
        })
    return board


def comp_tier(top4_rate, avg_place):
    if top4_rate >= 55 and avg_place <= 4.1:
        return "S"
    if top4_rate >= 52 and avg_place <= 4.5:
        return "A"
    if top4_rate >= 48 and avg_place <= 5.0:
        return "B"
    return "C"


def team_comps_from_stats(aggregated, catalog, limit=12):
    comps = []
    for key, bucket in aggregated["comps"].items():
        games = bucket["games"]
        if games < 2:
            continue
        top4_rate = pct(bucket["top4"], games)
        win_rate = pct(bucket["wins"], games)
        avg_place = avg(bucket["placements"])
        trait_ids = [trait_id for trait_id, _ in bucket["traits"].most_common(4)]
        trait_vi = catalog["traitViNames"]
        core_traits = []
        for trait_id in trait_ids:
            count = bucket["traits"][trait_id]
            core_traits.append(f"{count} {trait_vi.get(trait_id, trait_id)}")
        unit_ids = [champion_id for champion_id, _ in bucket["units"].most_common(8)]
        if not unit_ids:
            continue
        star3 = {
            champion_id: bucket["star3"][champion_id] >= max(1, games // 2)
            for champion_id in unit_ids
        }
        reroll = any(
            star3[champion_id] and catalog["championById"][champion_id]["cost"] <= 3
            for champion_id in unit_ids
        )
        augments = [
            catalog["augmentViNames"].get(augment_id, augment_id)
            for augment_id, _ in bucket["augments"].most_common(3)
        ]
        carousel = [catalog["itemViNames"][item_id] for item_id in CANONICAL_ITEM_IDS if item_id in catalog["itemViNames"]][:3]
        comps.append({
            "id": normalize(key).replace(" ", "_"),
            "name": f"{core_traits[0]} - {catalog['championById'][unit_ids[0]]['nameVi']}" if core_traits else key,
            "tier": comp_tier(top4_rate, avg_place),
            "playstyle": "Slow Roll 3 Sao" if reroll else "Fast 8 (Lên cấp 8 ở 4-2)",
            "top4Rate": top4_rate,
            "winRate": win_rate,
            "avgPlace": avg_place,
            "pickRate": pct(games, aggregated["participants"]),
            "coreTraits": core_traits,
            "augments": augments,
            "carouselPriority": carousel or canonical_item_names(catalog),
            "earlyGameNote": f"Thống kê từ {games} trận xếp hạng cao.",
            "board": build_board(unit_ids, catalog, star3, bucket["unit_items"]),
            "sampleSize": games,
            "isHeuristic": False,
        })
    comps.sort(key=lambda comp: (comp["avgPlace"], -comp["top4Rate"]))
    return comps[:limit]


def champion_profiles_from_stats(aggregated, catalog, limit=30):
    profiles = []
    participants = aggregated["participants"]
    for champion_id, bucket in aggregated["champions"].items():
        games = bucket["games"]
        if games < 2:
            continue
        champ = catalog["championById"].get(champion_id)
        if not champ:
            continue
        if bucket["combos"]:
            best_combo, combo_games = bucket["combos"].most_common(1)[0]
            bis_items = list(best_combo)
        else:
            bis_items = [item_id for item_id, _ in bucket["items"].most_common(3)]
        flex_items = [
            item_id for item_id, _ in bucket["items"].most_common(8)
            if item_id not in bis_items
        ][:3]
        combos = []
        for combo, combo_games in bucket["combos"].most_common(3):
            combos.append({
                "items": list(combo),
                "winRate": pct(bucket["combo_wins"][combo], combo_games),
                "pickRate": pct(combo_games, games),
                "games": combo_games,
            })
        profiles.append({
            "championId": champion_id,
            "championName": champ["nameVi"],
            "cost": champ["cost"],
            "traits": champ["traits"],
            "top4Rate": pct(bucket["top4"], games),
            "winRate": pct(bucket["wins"], games),
            "pickRate": pct(games, participants),
            "avgPlace": avg(bucket["placements"]),
            "bisItems": bis_items,
            "flexItems": flex_items,
            "itemCombos": combos,
            "sampleSize": games,
            "isHeuristic": False,
        })
    profiles.sort(key=lambda profile: (-profile["cost"], -profile["top4Rate"]))
    return profiles[:limit]


def clamp(value):
    return max(0.0, min(1.0, value))


def normalize_metric(values, absolute):
    """Min-max within the sampled augments; fall back to fixed anchors.

    The fallback matters when only one augment has a sample (or all sampled
    augments share the same value): min-max would otherwise collapse to 0.
    """
    if not values:
        return []
    low, high = min(values), max(values)
    if len(values) >= 2 and high > low:
        return [(value - low) / (high - low) for value in values]
    return [clamp(absolute(value)) for value in values]


def tier_from_score(score) -> str:
    if score >= 0.85:
        return "S"
    if score >= 0.70:
        return "A"
    if score >= 0.55:
        return "B"
    if score >= 0.40:
        return "C"
    return "D"


def apply_augment_stats(aggregated, catalog, overrides=None):
    overrides = overrides or {}
    stats = {}
    for entry in catalog["augments"]:
        bucket = aggregated["augments"].get(entry["id"]) if aggregated else None
        override = overrides.get(entry["id"])
        games = int((override or {}).get("games") or (bucket["games"] if bucket else 0) or 0)
        if override:
            top4_rate = float(override.get("top4Rate", 0.0) or 0.0)
            win_rate = float(override.get("winRate", 0.0) or 0.0)
            pick_rate = float(override.get("pickRate", 0.0) or 0.0)
            avg_place = float(override.get("avgPlace", 0.0) or 0.0)
        elif bucket and games:
            top4_rate = pct(bucket["top4"], games)
            win_rate = pct(bucket["wins"], games)
            pick_rate = pct(games, aggregated["participants"])
            avg_place = avg(bucket["placements"])
        else:
            top4_rate = win_rate = pick_rate = avg_place = 0.0
        stats[entry["id"]] = {
            "games": games,
            "top4Rate": top4_rate,
            "winRate": win_rate,
            "pickRate": pick_rate,
            "avgPlace": avg_place,
        }

    scored_ids = [augment_id for augment_id, value in stats.items() if value["games"] >= 5]
    norm_win = dict(zip(
        scored_ids,
        normalize_metric([stats[i]["winRate"] for i in scored_ids], lambda v: v / 25.0),
    ))
    norm_top4 = dict(zip(
        scored_ids,
        normalize_metric([stats[i]["top4Rate"] for i in scored_ids], lambda v: (v - 40.0) / 25.0),
    ))
    norm_pick = dict(zip(
        scored_ids,
        normalize_metric([stats[i]["pickRate"] for i in scored_ids], lambda v: v / 15.0),
    ))

    result = []
    for entry in catalog["augments"]:
        value = stats[entry["id"]]
        item = dict(entry)
        item.update({
            "winRate": round(value["winRate"], 1),
            "top4Rate": round(value["top4Rate"], 1),
            "pickRate": round(value["pickRate"], 1),
            "avgPlace": round(value["avgPlace"], 2),
            "sampleSize": value["games"],
        })
        augment_id = entry["id"]
        if augment_id in scored_ids:
            score = (
                0.5 * norm_win[augment_id]
                + 0.3 * norm_top4[augment_id]
                + 0.2 * norm_pick[augment_id]
            )
            item["tier"] = tier_from_score(score)
            item["isHeuristic"] = False
            item["tierBasis"] = "ranked sample (score = 0.5*win + 0.3*top4 + 0.2*pick)"
            item["score"] = round(score, 3)
        else:
            # No ranked sample: rank-based tier is a labelled heuristic.
            item["tier"] = {"silver": "C", "gold": "B", "prismatic": "A"}[entry["rank"]]
            item["isHeuristic"] = True
            item["tierBasis"] = "heuristic (rank default, no ranked sample)"
        result.append(item)
    return result


# --------------------------------------------------------------------------- #
# META_STATS_URL community records
# --------------------------------------------------------------------------- #
def fetch_community_records(sources):
    url = os.environ.get("META_STATS_URL", "").strip()
    if not url:
        set_source(sources, "TacticsTools", "skipped", "META_STATS_URL not configured")
        return []
    try:
        data = request_json(url, "META_STATS_URL", timeout=20, retries=2)
    except FetchError as exc:
        set_source(sources, "TacticsTools", "failed", str(exc))
        return []
    if isinstance(data, dict):
        data = data.get("records") or data.get("data") or data.get("stats")
    if not isinstance(data, list) or not all(isinstance(record, dict) for record in data):
        set_source(sources, "TacticsTools", "failed", "expected a JSON list of records")
        return []
    set_source(sources, "TacticsTools", "ok", f"{len(data)} stat records loaded")
    return data


def record_games(record):
    for key in ("games", "sampleSize", "matches", "gamesPlayed"):
        try:
            value = int(record.get(key) or 0)
            if value > 0:
                return value
        except (TypeError, ValueError):
            continue
    return 0


def record_ids(record, key_candidates, lookup):
    ids = []
    for key in key_candidates:
        value = record.get(key)
        if isinstance(value, str):
            resolved = resolve_id(value, lookup)
            if resolved and resolved not in ids:
                ids.append(resolved)
        elif isinstance(value, list):
            for raw in value:
                resolved = resolve_id(raw if isinstance(raw, str) else raw.get("id") if isinstance(raw, dict) else None, lookup)
                if resolved and resolved not in ids:
                    ids.append(resolved)
    return ids


def community_stats(records, catalog):
    """Translate community records into comps, champion profiles and augment overrides."""
    champion_entries = []
    augment_overrides = {}
    comps = []
    games = []
    heuristic_used = False

    for record in records:
        sample = record_games(record)
        if sample:
            games.append(sample)
        record_kind = normalize(record.get("type") or record.get("kind"))
        augment_ids = record_ids(record, ("augmentId", "augment", "augmentName"), catalog["augmentLookup"])
        champion_ids = record_ids(
            record,
            ("championId", "champion", "championName", "unitId"),
            catalog["championLookup"],
        )
        is_comp = (
            record_kind in ("comp", "teamcomp", "team_composition")
            or any(key in record for key in ("coreChampionIds", "coreChampions", "board", "units", "teamComp"))
        )

        if is_comp:
            if not champion_ids:
                champion_ids = record_ids(
                    record, ("coreChampionIds", "coreChampions"), catalog["championLookup"]
                )
            if not champion_ids:
                continue
            trait_ids = record_ids(record, ("coreTraits", "traits", "traitIds"), catalog["traitLookup"])
            trait_vi = catalog["traitViNames"]
            core_traits = []
            for index, trait_id in enumerate(trait_ids[:4]):
                core_traits.append(f"{index + 1} {trait_vi.get(trait_id, trait_id)}")
            board_source = record.get("board") if isinstance(record.get("board"), list) else None
            board = []
            if board_source:
                for unit in board_source:
                    if not isinstance(unit, dict):
                        continue
                    champion_id = resolve_id(unit.get("id") or unit.get("championId"), catalog["championLookup"])
                    if not champion_id:
                        continue
                    champ = catalog["championById"][champion_id]
                    board.append({
                        "id": champion_id,
                        "name": champ["nameVi"],
                        "cost": champ["cost"],
                        "traits": champ["traits"],
                        "row": int(unit.get("row") or 0),
                        "col": int(unit.get("col") or 0),
                        "isThreeStar": bool(unit.get("isThreeStar")),
                        "isCarry": bool(unit.get("isCarry")),
                        "items": record_ids(unit, ("items",), catalog["itemLookup"]),
                        "flexItems": record_ids(unit, ("flexItems",), catalog["itemLookup"]),
                    })
            else:
                board = build_board(champion_ids, catalog)
            carousel = record_ids(record, ("carouselPriority", "carousel"), catalog["itemLookup"])
            carousel_names = [catalog["itemViNames"].get(item_id, item_id) for item_id in carousel]
            comps.append({
                "id": normalize(record.get("id") or "-".join(champion_ids[:2])).replace(" ", "_"),
                "name": str(record.get("name") or f"{core_traits[0]} - {catalog['championById'][champion_ids[0]]['nameVi']}" if core_traits else "-".join(catalog["championById"][i]["nameVi"] for i in champion_ids[:2])),
                "tier": str(record.get("tier") or "A").upper()[:1],
                "playstyle": str(record.get("playstyle") or "Fast 8 (Lên cấp 8 ở 4-2)"),
                "top4Rate": float(record.get("top4Rate") or record.get("top4") or 0.0),
                "winRate": float(record.get("winRate") or record.get("win") or 0.0),
                "avgPlace": float(record.get("avgPlace") or 0.0),
                "pickRate": float(record.get("pickRate") or 0.0),
                "coreTraits": core_traits,
                "augments": [
                    catalog["augmentViNames"].get(augment_id, augment_id)
                    for augment_id in record_ids(record, ("augments",), catalog["augmentLookup"])
                ],
                "carouselPriority": carousel_names or canonical_item_names(catalog),
                "earlyGameNote": str(record.get("earlyGameNote") or f"Thống kê cộng đồng: {sample} trận."),
                "board": board,
                "sampleSize": sample,
                "isHeuristic": False,
            })
            continue

        if augment_ids:
            for augment_id in augment_ids:
                augment_overrides[augment_id] = {
                    "games": sample,
                    "top4Rate": float(record.get("top4Rate") or record.get("top4") or 0.0),
                    "winRate": float(record.get("winRate") or record.get("win") or 0.0),
                    "pickRate": float(record.get("pickRate") or 0.0),
                    "avgPlace": float(record.get("avgPlace") or 0.0),
                }
            continue

        if champion_ids:
            champion_id = champion_ids[0]
            champ = catalog["championById"][champion_id]
            bis_ids = record_ids(record, ("bisItems", "items", "bestItems"), catalog["itemLookup"])
            flex_ids = record_ids(record, ("flexItems",), catalog["itemLookup"])
            combos = []
            for combo in record.get("itemCombos") or []:
                if not isinstance(combo, dict):
                    continue
                combo_ids = record_ids(combo, ("items",), catalog["itemLookup"])
                if combo_ids:
                    try:
                        combo_games = int(combo.get("games") or 0)
                    except (TypeError, ValueError):
                        combo_games = 0
                    combos.append({
                        "items": combo_ids,
                        "winRate": float(combo.get("winRate") or 0.0),
                        "pickRate": float(combo.get("pickRate") or 0.0),
                        "games": combo_games,
                    })
            champion_entries.append({
                "championId": champion_id,
                "championName": champ["nameVi"],
                "cost": champ["cost"],
                "traits": champ["traits"],
                "top4Rate": float(record.get("top4Rate") or record.get("top4") or 0.0),
                "winRate": float(record.get("winRate") or record.get("win") or 0.0),
                "pickRate": float(record.get("pickRate") or 0.0),
                "avgPlace": float(record.get("avgPlace") or 0.0),
                "bisItems": bis_ids,
                "flexItems": [item_id for item_id in flex_ids if item_id not in bis_ids][:3],
                "itemCombos": combos[:3],
                "sampleSize": sample,
                "isHeuristic": False,
            })
        else:
            heuristic_used = True

    comps.sort(key=lambda comp: (comp["avgPlace"], -comp["top4Rate"]))
    champion_entries.sort(key=lambda profile: (-profile["cost"], -profile["top4Rate"]))
    return {
        "comps": comps[:12],
        "profiles": champion_entries[:30],
        "augmentOverrides": augment_overrides,
        "sampleSize": max(games) if games else 0,
        "heuristicUsed": heuristic_used,
    }


# --------------------------------------------------------------------------- #
# Catalogue-only heuristic (explicitly labelled, zero invented rates)
# --------------------------------------------------------------------------- #
def heuristic_meta(catalog):
    trait_groups = defaultdict(list)
    for champion in catalog["champions"]:
        for trait_id in champion["traits"]:
            trait_groups[trait_id].append(champion)
    ranked_traits = sorted(
        ((trait_id, units) for trait_id, units in trait_groups.items() if len(units) >= 4),
        key=lambda pair: (max(unit["cost"] for unit in pair[1]), len(pair[1])),
        reverse=True,
    )[:8]

    comps = []
    profiles = []
    profile_ids = set()
    front_cols = [3, 2, 4, 1, 5, 0, 6]
    back_cols = [6, 5, 0, 1, 4, 2, 3]
    for index, (trait_id, units) in enumerate(ranked_traits):
        ordered = sorted(units, key=lambda unit: (-unit["cost"], normalize(unit["nameVi"])))[:8]
        if not ordered:
            continue
        label = catalog["traitViNames"].get(trait_id, trait_id)
        trait_count = sum(1 for unit in ordered if trait_id in unit["traits"])
        carries = [unit for unit in ordered if unit["role"] in ("Carry", "Caster")][:2] or ordered[:1]
        item_names = catalog["itemViNames"]
        bis_ids = [item_id for item_id in CANONICAL_ITEM_IDS if item_id in item_names][:3]
        board = []
        front_index = 0
        back_index = 0
        for champion in ordered:
            is_carry = champion in carries
            if champion["role"] == "Tank" or champion["cost"] <= 2:
                row = 0 if front_index < 7 else 1
                col = front_cols[front_index % 7]
                front_index += 1
            else:
                row = 3 if back_index < 7 else 2
                col = back_cols[back_index % 7]
                back_index += 1
            board.append({
                "id": champion["id"],
                "name": champion["nameVi"],
                "cost": champion["cost"],
                "traits": champion["traits"],
                "row": row,
                "col": col,
                "isThreeStar": False,
                "isCarry": is_carry,
                "items": bis_ids if is_carry else [],
                "flexItems": [],
            })
            if champion["id"] not in profile_ids and (is_carry or champion["cost"] >= 4):
                profile_ids.add(champion["id"])
                profiles.append({
                    "championId": champion["id"],
                    "championName": champion["nameVi"],
                    "cost": champion["cost"],
                    "traits": champion["traits"],
                    "top4Rate": 0.0,
                    "winRate": 0.0,
                    "pickRate": 0.0,
                    "avgPlace": 0.0,
                    "bisItems": bis_ids if is_carry else bis_ids[:2],
                    "flexItems": [],
                    "itemCombos": [],
                    "sampleSize": 0,
                    "isHeuristic": True,
                })
        comps.append({
            "id": f"auto_{index}_{normalize(label).replace(' ', '_')}",
            "name": f"{trait_count} {label} - " + " & ".join(unit["nameVi"] for unit in carries),
            "tier": "S" if index < 2 else ("A" if index < 5 else "B"),
            "playstyle": "Fast 8 (Lên cấp 8 ở 4-2)",
            "top4Rate": 0.0,
            "winRate": 0.0,
            "avgPlace": 0.0,
            "pickRate": 0.0,
            "coreTraits": [f"{trait_count} {label}"],
            "augments": [],
            "carouselPriority": canonical_item_names(catalog),
            "earlyGameNote": f"Gợi ý từ danh mục {HEURISTIC_LABEL}; không có số liệu xếp hạng.",
            "board": board,
            "sampleSize": 0,
            "isHeuristic": True,
            "tierBasis": "heuristic (catalogue coverage, no ranked sample)",
        })
    profiles.sort(key=lambda profile: (-profile["cost"], normalize(profile["championName"])))
    return comps[:12], profiles[:30]


# --------------------------------------------------------------------------- #
# Output
# --------------------------------------------------------------------------- #
def write_atomic(payload, path):
    directory = os.path.dirname(path)
    os.makedirs(directory, exist_ok=True)
    handle, tmp_path = tempfile.mkstemp(prefix=".meta_data.", suffix=".json", dir=directory)
    os.close(handle)
    try:
        with open(tmp_path, "w", encoding="utf-8") as stream:
            json.dump(payload, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
        with open(tmp_path, encoding="utf-8") as stream:
            parsed = json.load(stream)
        required = (
            "schemaVersion", "updatedAt", "patch", "setNumber", "setName", "locale",
            "source", "sources", "champions", "traits", "items", "augments",
            "teamComps", "championItemProfiles", "sampleSize",
        )
        missing = [key for key in required if key not in parsed]
        if missing:
            raise ValueError(f"missing keys: {', '.join(missing)}")
        os.replace(tmp_path, path)
    finally:
        if os.path.exists(tmp_path):
            os.remove(tmp_path)


def main():
    sources_map = {}
    patch = "unknown"
    try:
        versions = fetch_with_retries(VERSIONS_URL, "Data Dragon versions", timeout=20, retries=3)
        if not isinstance(versions, list) or not versions:
            raise FetchError("empty versions.json")
        candidate = str(versions[0]).strip()
        if not re.match(r"^\d+\.\d+", candidate):
            raise FetchError(f"unexpected patch format: {candidate}")
        patch = candidate
    except (FetchError, OSError) as exc:
        log(f"warn: patch lookup failed: {exc}")

    raws = {}
    catalog_details = []
    for locale, url in CDRAGON_URLS.items():
        try:
            raws[locale] = fetch_with_retries(url, f"CommunityDragon {locale}", timeout=60, retries=3)
            catalog_details.append(f"{locale} ok")
        except (FetchError, OSError) as exc:
            log(f"warn: CommunityDragon {locale} failed: {exc}")
            catalog_details.append(f"{locale} failed")

    catalog = {
        "setNumber": 0, "setName": "TFT", "champions": [], "championLookup": {},
        "traits": [], "traitLookup": {}, "items": [], "itemLookup": {},
        "augments": [], "augmentLookup": {}, "traitViNames": {}, "traitEnNames": {},
        "itemViNames": {}, "augmentViNames": {}, "championById": {},
    }
    if raws:
        try:
            set_number, sets = select_normal_set(raws)
            catalog = build_catalog(raws, set_number, sets)
            catalog_details.append(f"Set {set_number} ({catalog['setName']})")
        except FetchError as exc:
            catalog_details.append(f"set selection failed: {exc}")
    cd_status = "ok" if catalog["champions"] else "failed"

    api_key = os.environ.get("RIOT_API_KEY", "").strip()
    region = os.environ.get("RIOT_REGION", "vn2").strip()
    routing = os.environ.get("RIOT_ROUTING", "sea").strip()
    matches = []
    riot_detail = f"Data Dragon patch {patch}; RIOT_API_KEY not set"
    riot_status = "skipped"
    if api_key:
        riot_status = "failed"
        riot_detail = f"Data Dragon patch {patch}; match fetch failed"
        try:
            matches = fetch_riot_matches(api_key, region, routing, sources_map)
            if matches:
                riot_status = "ok"
                riot_detail = f"{len(matches)} matches ({region}/{routing}); Data Dragon patch {patch}"
            else:
                riot_detail = f"no matches returned ({region}/{routing}); Data Dragon patch {patch}"
        except Exception as exc:  # defensive: one source must never kill the run
            riot_detail = f"match fetch error ({type(exc).__name__}); Data Dragon patch {patch}"
    set_source(sources_map, "Riot API", riot_status, riot_detail)
    set_source(sources_map, "CommunityDragon", cd_status, "; ".join(catalog_details))

    records = fetch_community_records(sources_map)
    community = community_stats(records, catalog) if records else None

    heuristic_used = False
    sample_size = 0
    source_parts = []
    aggregated = None
    augment_overrides = {}

    if matches:
        try:
            aggregated = aggregate_matches(matches, catalog)
            sample_size = len(matches)
            source_parts.append(f"Riot API ({sample_size} trận)")
        except Exception as exc:
            log(f"warn: match aggregation failed ({type(exc).__name__})")
            aggregated = None

    if community and (community["comps"] or community["profiles"] or community["augmentOverrides"]):
        sample_size = max(sample_size, community["sampleSize"])
        source_parts.append(f"TacticsTools ({len(records)} bản ghi)")
        augment_overrides.update(community["augmentOverrides"])
        heuristic_used = heuristic_used or community["heuristicUsed"]
    elif records and community:
        heuristic_used = True

    if aggregated:
        comps = team_comps_from_stats(aggregated, catalog)
        profiles = champion_profiles_from_stats(aggregated, catalog)
    elif community and community["comps"]:
        comps = community["comps"]
        profiles = community["profiles"]
    else:
        comps, profiles = heuristic_meta(catalog)
        heuristic_used = True

    if not comps:
        comps, fallback_profiles = heuristic_meta(catalog)
        profiles = profiles or fallback_profiles
        heuristic_used = True
    if not profiles:
        _, profiles = heuristic_meta(catalog)
        heuristic_used = True

    augments = apply_augment_stats(aggregated, catalog, augment_overrides)
    if any(entry["isHeuristic"] for entry in augments):
        heuristic_used = True

    if heuristic_used:
        source_parts.append(HEURISTIC_LABEL)
    if not source_parts:
        source_parts.append(HEURISTIC_LABEL)
    source_parts.append(f"patch {patch}, {catalog['setName']}")

    payload = {
        "schemaVersion": 2,
        "updatedAt": datetime.now(timezone.utc).isoformat(),
        "patch": patch,
        "setNumber": catalog["setNumber"],
        "setName": catalog["setName"],
        "locale": "vi_vn",
        "source": " + ".join(source_parts),
        "sources": [sources_map[name] for name in ("Riot API", "CommunityDragon", "TacticsTools")],
        "sampleSize": sample_size,
        "statBasis": "heuristic (no ranked sample)" if heuristic_used else "ranked sample",
        "champions": catalog["champions"],
        "traits": catalog["traits"],
        "items": catalog["items"],
        "augments": augments,
        "teamComps": comps,
        "championItemProfiles": profiles,
    }

    write_atomic(payload, OUTPUT_PATH)
    log(
        f"Saved {OUTPUT_PATH}: patch {patch}, {catalog['setName']}, "
        f"champions={len(payload['champions'])}, traits={len(payload['traits'])}, "
        f"items={len(payload['items'])}, augments={len(augments)}, "
        f"teamComps={len(comps)}, championItemProfiles={len(profiles)}, "
        f"sampleSize={sample_size}, statBasis={payload['statBasis']}"
    )
    for source in payload["sources"]:
        log(f"  source {source['name']}: {source['status']} - {source['detail']}")


if __name__ == "__main__":
    main()
