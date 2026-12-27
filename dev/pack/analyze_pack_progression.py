"""Audit a live Cleanroom recipe snapshot and its staged BetterQuesting and language files."""

from __future__ import annotations

import argparse
from collections import Counter, defaultdict, deque
import json
from pathlib import Path
import re
import sys

TIERS = "ULV LV MV HV EV IV LuV ZPM UV UHV UEV UIV UXV OpV MAX".split()
MODS = ("gregtech", "gtqtcore", "drtech", "pollution")
VANILLA_RAW = set("""
log log2 planks cobblestone stone dirt gravel sand sandstone clay clay_ball grass flint sapling leaves leaves2
coal_ore iron_ore gold_ore diamond_ore emerald_ore lapis_ore redstone_ore lit_redstone_ore quartz_ore
coal diamond emerald redstone quartz netherrack soul_sand obsidian end_stone glowstone_dust
wheat wheat_seeds carrot potato beetroot beetroot_seeds reeds melon melon_seeds pumpkin pumpkin_seeds
cactus brown_mushroom red_mushroom apple egg wool leather feather bone string slime_ball rotten_flesh
spider_eye gunpowder ender_pearl blaze_rod ghast_tear magma_cream prismarine_shard
""".split())
ORE_PREFIXES = ("ore_", "small_ore_", "meta_raw_ore", "raw_ore_")
RAW_FLUIDS = {"water", "lava", "air", "oil", "oil_heavy", "oil_light", "oil_medium", "natural_gas"}
RAW_KEY = re.compile(r"[a-z][a-z0-9_:-]*(?:\.[\w-]+)+", re.ASCII)
TYPE_SUFFIX = re.compile(r":\d+$")


def read_json(path):
    with path.open(encoding="utf-8-sig") as stream:
        return json.load(stream)


def map_health(snapshot):
    counts = {}
    tiers = Counter(dict.fromkeys(TIERS, 0))
    for row in snapshot["recipeMaps"]:
        name = row["unlocalizedName"]
        if name in counts:
            raise ValueError(f"Duplicate RecipeMap {name}")
        counts[name] = row["recipeCount"]
        tiers.update(row["voltageTierCounts"])
    densest = sorted(counts, key=lambda name: (-counts[name], name))[:15]
    return {
        "totalMaps": len(counts), "totalRecipes": sum(counts.values()),
        "emptyMaps": sorted(name for name, n in counts.items() if not n),
        "voltageTierCounts": dict(tiers),
        "densestMaps": [{"map": name, "recipes": counts[name]} for name in densest],
    }


def plain(value):
    if isinstance(value, dict):
        return {TYPE_SUFFIX.sub("", k): plain(v) for k, v in value.items()}
    if isinstance(value, list):
        return [plain(v) for v in value]
    return value


def rows(value):
    return value.values() if isinstance(value, dict) else value


def prerequisite_cycles(graph):
    """Find cycle witnesses, including self-loops, without a recursion depth limit."""
    seen, found = set(), []
    for start in sorted(graph):
        if start in seen:
            continue
        path = [start]
        active = {start: 0}
        seen.add(start)
        stack = [iter(graph[start])]
        while stack:
            node = next(stack[-1], None)
            if node is None:
                del active[path.pop()]
                stack.pop()
            elif node in active:
                found.append(path[active[node]:] + [node])
            elif node in graph and node not in seen:
                seen.add(node)
                active[node] = len(path)
                path.append(node)
                stack.append(iter(graph[node]))
    return found


def quest_audit(data, items, fluids, machine_stacks):
    root = plain(data)
    database = list(rows(root["questDatabase"]))
    lines = list(rows(root["questLines"]))
    graph, broken, dangling, raw_keys = {}, [], [], []
    text_counts = {"name": Counter(), "desc": Counter()}
    machine_items = {s.partition("@")[0] for s in machine_stacks}

    def check_stack(stack, role, owner):
        if isinstance(stack, str):
            parts = stack.split()
            stack = {"id": parts[0], "Damage": int(parts[2]) if len(parts) >= 3 else 0} if parts else {}
        item = stack.get("id")
        if not item:
            return
        tag = stack.get("tag", {})
        meta = int(stack.get("Damage", 0))
        source = {**owner, "role": role}
        if stack.get("OreDict"):
            source["oreAlternative"] = stack["OreDict"]
        if item == "betterquesting:placeholder":
            broken.append(dict(source, kind="placeholder", id=tag.get("orig_id"), meta=tag.get("orig_meta", 0)))
        elif item not in items:
            broken.append(dict(source, kind="unregisteredItem", id=item, meta=meta))
        elif item in machine_items and meta != 32767 and f"{item}@{meta}" not in machine_stacks:
            broken.append(dict(source, kind="unknownMachineMeta", id=item, meta=meta))
        if item.endswith(":facade") and isinstance(tag.get("item"), str) and tag["item"] not in items:
            broken.append(dict(source, kind="unregisteredItem", id=tag["item"], container=item))
        if isinstance(tag.get("textureBlock"), dict):
            check_stack(tag["textureBlock"], role, dict(owner, container=item))
        if tag.get("FluidName") and tag["FluidName"] not in fluids:
            broken.append(dict(source, kind="unregisteredFluid", id=tag["FluidName"], container=item))

    def properties(entry, owner):
        props = entry.get("properties", {}).get("betterquesting", {})
        check_stack(props.get("icon", {}), "icon", owner)
        for field in ("name", "desc"):
            text = re.sub(r"\u00a7[0-9a-fk-or]", "", props.get(field, ""), flags=re.I).strip()
            kind = "humanText"
            if RAW_KEY.fullmatch(text):
                raw_keys.append({**owner, "field": field, "key": text})
                kind = "rawKeyCandidate"
            elif text in ("", "New Quest", "No Description"):
                kind = "placeholder" if text else "empty"
            if "quest" in owner:
                text_counts[field][kind] += 1

    for quest in database:
        qid = int(quest["questID"])
        if qid in graph:
            raise ValueError(f"Duplicate quest ID {qid}")
        graph[qid] = [int(p) for p in quest.get("preRequisites", [])]
        properties(quest, {"quest": qid})
        for task in rows(quest.get("tasks", {})):
            owner = {"quest": qid, "task": task.get("index"), "taskType": task.get("taskID")}
            for stack in rows(task.get("requiredItems", {})):
                check_stack(stack, "requirement", owner)
            for fluid in rows(task.get("requiredFluids", {})):
                if fluid["FluidName"] not in fluids:
                    broken.append(dict(owner, role="requirement", kind="unregisteredFluid", id=fluid["FluidName"]))
        for reward in rows(quest.get("rewards", {})):
            for field in ("rewards", "choices"):
                for stack in rows(reward.get(field, {})):
                    check_stack(stack, field, {"quest": qid, "reward": reward.get("index")})
    for line in lines:
        line_id = line["lineID"]
        properties(line, {"line": line_id})
        for entry in rows(line.get("quests", {})):
            if int(entry["id"]) not in graph:
                dangling.append({"line": line_id, "quest": entry["id"]})

    return {
        "totalQuests": len(database), "totalQuestlines": len(lines),
        "unregisteredItems": sorted({f["id"] for f in broken if f["kind"] == "unregisteredItem"}),
        "unregisteredFluids": sorted({f["id"] for f in broken if f["kind"] == "unregisteredFluid"}),
        "referenceCounts": dict(Counter(f["kind"] for f in broken)), "referenceIssues": broken,
        "brokenPrerequisites": [{"quest": q, "missing": p} for q, deps in graph.items() for p in deps if p not in graph],
        "prerequisiteCycles": prerequisite_cycles(graph), "brokenQuestlineLinks": dangling,
        "rawTranslationKeyCandidates": raw_keys, "questTextCounts": text_counts,
        "scope": "Raw-looking keys and cycles are review candidates. OR and optional tasks can provide alternatives.",
    }


def stack_id(value):
    return sys.intern(value if "@" in value else value + "@0")


def natural(item):
    mod, _, path = item.partition(":")
    if mod == "minecraft":
        return path in VANILLA_RAW
    return mod in MODS and path.startswith(ORE_PREFIXES)


def coverage(reached, total):
    return {"reachable": reached, "total": total, "percent": round(100 * reached / total, 2) if total else None}


def reachability(snapshot, items, fluids, machines):
    """Queue each resource once. Any alternative fills one slot, all slots unlock the outputs."""
    crafting = snapshot["craftingRecipes"]
    edges, remaining = [], []
    waiting = defaultdict(list)
    skipped = Counter()
    seeds = {stack_id(item) for item in items if natural(item)}
    seeds.update("fluid:" + name for name in RAW_FLUIDS & fluids)

    def add_edge(edge, crafted):
        if edge.get("unresolvedInputs"):
            skipped["unresolvedInputs"] += 1
            return
        products = [edge.get("outItem")] if crafted else edge["outItems"]
        outputs = [stack_id(v) for v in products if v and v.partition("@")[0] in items
                   and not v.endswith("@32767") and v.partition("@")[0] != "minecraft:air"]
        outputs.extend("fluid:" + name for name in edge.get("outFluids", ()) if name in fluids)
        if not outputs:
            skipped["noConcreteOutput"] += 1
            return
        inputs = edge["inItems"]
        choices = edge.get("itemAlternatives")
        if choices and len(choices) != len(inputs):
            raise ValueError("itemAlternatives must be aligned with inItems")
        groups = []
        for i, item in enumerate(inputs):
            options = dict.fromkeys((item, *choices[i])) if choices and choices[i] else (item,)
            group = tuple(stack_id(v) for v in options if v and v.partition("@")[0] in items)
            groups.append(group)
        groups += [("fluid:" + name,) if name in fluids else () for name in edge.get("inFluids", ())]
        if not groups or not all(groups):
            skipped["noInputs" if not groups else "unknownIngredient"] += 1
            return
        index = len(edges)
        for slot, group in enumerate(groups):
            for resource in group:
                waiting[resource].append((index, slot))
                base, sep, meta = resource.partition("@")
                if sep and meta != "32767" and natural(base):
                    seeds.add(resource)
        remaining.append(len(groups))
        edges.append((groups, outputs, edge.get("map", "crafting"), abs(edge.get("eut", 0))))

    for edge in snapshot["recipeEdges"]:
        add_edge(edge, False)
    for edge in crafting["recipes"]:
        add_edge(edge, True)

    reached = seeds.copy()
    queue = deque(sorted(seeds))
    while queue:
        resource = queue.popleft()
        triggers = waiting.pop(resource, [])
        if "@" in resource:
            triggers.extend(waiting.pop(resource.partition("@")[0] + "@32767", ()))
        for index, slot in triggers:
            groups, outputs, _, _ = edges[index]
            if not groups[slot]:
                continue
            groups[slot] = ()
            remaining[index] -= 1
            if remaining[index] == 0:
                for output in outputs:
                    if output not in reached:
                        reached.add(output)
                        queue.append(output)

    reached_items = {key.partition("@")[0] for key in reached if "@" in key}
    by_mod = {}
    for mod in MODS:
        ids = {k for k in items if k.startswith(mod + ":")}
        targets = [stack for stack, name in machines.items() if name.startswith(mod + ":")]
        by_mod[mod] = {
            "itemIds": coverage(len(ids & reached_items), len(ids)),
            "machines": coverage(sum(stack in reached for stack in targets), len(targets)),
        }

    # For each blocked product, prefer a recipe with the fewest unsatisfied slots.
    best = {}
    for i, (_, outputs, _, eut) in enumerate(edges):
        if not remaining[i]:
            continue
        for product in outputs:
            if product in reached:
                continue
            choice = (remaining[i], eut, i)
            if product not in best or choice < best[product]:
                best[product] = choice

    def upstream_example(target):
        path = []
        while target in best and target not in path and len(path) < 8:
            path.append(target)
            groups = edges[best[target][2]][0]
            group = min((g for g in groups if g), key=len)
            target = next((resource for resource in group if resource in best), group[0])
        reason = "cycle" if target in path else "depthLimit" if target in best else "noObservedProducer"
        return {"path": path + [target], "end": reason}

    candidates = []
    targets = [k for k in best if k.partition(":")[0] in MODS]
    for target in sorted(targets, key=lambda key: (key not in machines, -best[key][1], key))[:25]:
        count, eut, index = best[target]
        groups, _, name, _ = edges[index]
        missing = [g for g in groups if g]
        candidates.append({
            "output": target, "machine": machines.get(target), "map": name, "absEUt": eut,
            "upstreamExample": upstream_example(target),
            "blockedSlots": count, "missingAlternativesSample": [list(g[:4]) for g in missing[:5]],
        })
    no_producer = sorted(name for stack, name in machines.items() if stack not in reached and stack not in best)
    return {
        "method": "Heuristic BFS over item@meta and fluid slots. A base item counts when any variant is reached.",
        "limitations": "Ignores amounts, NBT, chance, power, machines, worldgen, loot, dynamic recipes and travel. "
                       "An unreachable result is a review candidate, not proof of a broken progression chain.",
        "rawSeeds": {"vanilla": sorted(VANILLA_RAW), "fluids": sorted(RAW_FLUIDS & fluids),
                     "orePrefixes": list(ORE_PREFIXES), "count": len(seeds)},
        "usableEdges": len(edges), "firedEdges": remaining.count(0), "skippedEdges": dict(skipped),
        "reachableStackVariants": sum("@" in v for v in reached),
        "reachableFluids": sum("@" not in v for v in reached),
        "byMod": by_mod, "blockedHighTierCandidates": candidates,
        "machinesWithoutObservedProducer": {"count": len(no_producer), "sample": no_producer[:25]},
    }


def analyze(snapshot, quests, lang_audit):
    items = {v.partition("@")[0] for v in snapshot["registeredItems"]}
    fluids = set(snapshot["registeredFluids"])
    registry = snapshot["registeredMtes"]
    machines = {stack_id(m["item"]): m["id"] for m in registry["entries"] if m.get("item")}
    health = map_health(snapshot)
    crafting = snapshot["craftingRecipes"]
    health["capturedRecipeEdges"] = len(snapshot["recipeEdges"])
    health["craftingRecipes"] = crafting["count"]
    health["capturedCraftingEdges"] = len(crafting["recipes"])
    health["dynamicCraftingOutputs"] = crafting.get("dynamicOutputs", 0)
    health["craftingReadErrors"] = crafting.get("errors", 0)
    partial = health["totalRecipes"] != health["capturedRecipeEdges"] or crafting["count"] != len(crafting["recipes"])
    health["partialGraph"] = partial
    complete_mtes = len(machines) == registry["count"]
    return {
        "registries": {"items": len(items), "fluids": len(fluids), "machines": registry["count"],
                       "machineStacksObserved": len(machines), "machineMetaCheckComplete": complete_mtes},
        "recipeMaps": health,
        "betterQuesting": quest_audit(quests, items, fluids, machines if complete_mtes else {}),
        "languageAudit": {
            **{key: value for key, value in lang_audit.items() if key.endswith("Count")},
            "guardedOverrideIssues": len(lang_audit.get("guardedOverrideIssues", [])),
            "gtqtOwnedIssues": len(lang_audit.get("gtqtOwnedIssues", [])),
        },
        "reachability": reachability(snapshot, items, fluids, machines),
    }


def first_file(*paths):
    for path in paths:
        if path.is_file():
            return path
    raise FileNotFoundError("Expected one of " + ", ".join(map(str, paths)))


def run_audit(snapshot_path, pack_path=None, *, quests=None, lang_audit=None, output=None):
    snapshot = Path(snapshot_path)
    folder = snapshot.parent
    if not pack_path and not (quests and lang_audit) and (folder / "result.json").is_file():
        pack_path = read_json(folder / "result.json")["packDir"]
    pack = Path(pack_path) if pack_path else folder
    bq_path = Path("config/betterquesting/DefaultQuests.json")
    quest_file = Path(quests) if quests else first_file(
        pack / "server" / bq_path, pack / "client" / bq_path, pack / bq_path, pack / "DefaultQuests.json")
    lang_file = Path(lang_audit) if lang_audit else first_file(pack / "lang-audit.json", pack / "lang_audit.json")
    target = Path(output) if output else folder / "tier2_progression_audit.json"
    if target.resolve() in {p.resolve() for p in (snapshot, quest_file, lang_file)}:
        raise ValueError("Audit output must be distinct from all inputs")
    result = analyze(read_json(snapshot), read_json(quest_file), read_json(lang_file))
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    maps, bq = result["recipeMaps"], result["betterQuesting"]
    print(f"Tier 2: maps={maps['totalMaps']} recipes={maps['totalRecipes']} empty={len(maps['emptyMaps'])} "
          f"partialGraph={maps['partialGraph']} quests={bq['totalQuests']} questlines={bq['totalQuestlines']} "
          f"missingItemIDs={len(bq['unregisteredItems'])} missingFluidIDs={len(bq['unregisteredFluids'])} "
          f"brokenPrereqs={len(bq['brokenPrerequisites'])} cycles={len(bq['prerequisiteCycles'])} "
          f"rawKeys={len(bq['rawTranslationKeyCandidates'])}")
    for mod, data in result["reachability"]["byMod"].items():
        print("Heuristic BFS", mod, *(f"{k}={v['reachable']}/{v['total']}" for k, v in data.items()))
    print("Tier 2 report", target)
    return target


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshot", required=True, type=Path)
    parser.add_argument("--pack", type=Path, help="Staged pack root; defaults to packDir in adjacent result.json")
    parser.add_argument("--quests", type=Path, help="Override the staged DefaultQuests.json path")
    parser.add_argument("--lang-audit", type=Path, help="Override the staged lang-audit.json path")
    parser.add_argument("--output", type=Path, help="Defaults to tier2_progression_audit.json beside the snapshot")
    args = parser.parse_args(argv)
    run_audit(args.snapshot, args.pack, quests=args.quests, lang_audit=args.lang_audit, output=args.output)


if __name__ == "__main__":
    main()
