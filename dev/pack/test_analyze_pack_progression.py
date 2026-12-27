"""Regression cases for the metadata-aware Tier 2 registry audit."""

from pathlib import Path
import sys
import unittest

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import analyze_pack_progression as audit


class ProgressionAuditTest(unittest.TestCase):
    def setUp(self):
        self.snapshot = {
            "recipeMaps": [
                {"unlocalizedName": "assembler", "recipeCount": 2, "voltageTierCounts": {"LV": 2}},
                {"unlocalizedName": "empty", "recipeCount": 0, "voltageTierCounts": {}},
            ],
            "recipeEdges": [
                {"map": "assembler", "eut": 16, "inItems": ["gtqtcore:part@2"], "inFluids": ["steam"],
                 "outItems": ["gtqtcore:mte@7"], "outFluids": []},
                {"map": "assembler", "eut": 16, "inItems": ["gtqtcore:part@1"], "inFluids": ["water"],
                 "outItems": ["gtqtcore:part@2"], "outFluids": ["steam"]},
            ],
            "craftingRecipes": {"count": 1, "recipes": [{
                "outItem": "gtqtcore:part@1", "inItems": ["minecraft:log@32767"],
            }]},
            "registeredItems": ["minecraft:log", "minecraft:planks", "gtqtcore:part", "gtqtcore:mte"],
            "registeredFluids": ["water", "steam"],
            "registeredMtes": {"count": 2, "entries": [
                {"id": "gtqtcore:assembler", "item": "gtqtcore:mte@7"},
                {"id": "gtqtcore:other", "item": "gtqtcore:mte@8"},
            ]},
        }
        self.quests = {
            "questDatabase:9": {
                "0:10": {"questID:3": 10, "preRequisites:11": [20, 99], "properties:10": {"betterquesting:10": {
                    "name:8": "quest.title.test", "desc:8": "Player-facing words.",
                    "icon:10": {"id:8": "gtqtcore:mte", "Damage:2": 8}}},
                    "tasks:9": {"0:10": {"requiredItems:9": {"0:10": {"id:8": "retired:item"}}}}},
                "1:10": {"questID:3": 20, "preRequisites:11": [10],
                         "rewards:9": {"0:10": {"choices:9": {"0:10": {"id:8": "gtqtcore:mte", "Damage:2": 9}}}}},
            },
            "questLines:9": {"0:10": {"lineID:3": 3, "quests:9": {"0:10": {"id:3": 10}}}},
        }

    def report(self):
        return audit.analyze(self.snapshot, self.quests, {"enKeyCount": 2, "gtqtOwnedIssues": [{}]})

    def test_registry_counts_empty_maps_and_truncation(self):
        report = self.report()
        maps = report["recipeMaps"]
        self.assertEqual(["empty"], maps["emptyMaps"])
        self.assertEqual(2, maps["totalRecipes"])
        self.assertEqual("assembler", maps["densestMaps"][0]["map"])
        self.assertEqual(2, maps["voltageTierCounts"]["LV"])
        self.assertEqual(1, report["languageAudit"]["gtqtOwnedIssues"])
        self.assertFalse(maps["partialGraph"])
        self.snapshot["recipeEdges"].pop()
        self.assertTrue(self.report()["recipeMaps"]["partialGraph"])

    def test_typed_bq_references_and_cycle_witness(self):
        bq = self.report()["betterQuesting"]
        self.assertEqual((2, 1), (bq["totalQuests"], bq["totalQuestlines"]))
        self.assertEqual(["retired:item"], bq["unregisteredItems"])
        self.assertEqual(1, bq["referenceCounts"]["unknownMachineMeta"])
        self.assertEqual([{"quest": 10, "missing": 99}], bq["brokenPrerequisites"])
        self.assertEqual([[10, 20, 10]], bq["prerequisiteCycles"])
        self.assertEqual([{"quest": 10, "field": "name", "key": "quest.title.test"}],
                         bq["rawTranslationKeyCandidates"])
        self.assertFalse(audit.prerequisite_cycles({i: [i + 1] for i in range(2500)}))

    def test_crafting_fluid_and_machine_metadata_chain(self):
        bfs = self.report()["reachability"]
        self.assertEqual(3, bfs["firedEdges"])
        self.assertEqual(2, bfs["reachableFluids"])
        self.assertEqual(50, bfs["byMod"]["gtqtcore"]["machines"]["percent"])
        self.assertEqual(100, bfs["byMod"]["gtqtcore"]["itemIds"]["percent"])
        self.assertEqual(["gtqtcore:other"], bfs["machinesWithoutObservedProducer"]["sample"])
        self.snapshot["recipeEdges"][1]["inItems"] = ["gtqtcore:part@2"]
        stalled = self.report()["reachability"]
        self.assertEqual(1, stalled["firedEdges"])
        blocked = stalled["blockedHighTierCandidates"][0]
        self.assertEqual("gtqtcore:mte@7", blocked["output"])
        self.assertEqual("cycle", blocked["upstreamExample"]["end"])

    def test_exact_metadata_and_wildcard_have_different_reachability(self):
        second = self.snapshot["recipeEdges"][1]
        second["inItems"] = ["gtqtcore:part@3"]
        self.assertEqual(1, self.report()["reachability"]["firedEdges"])
        second["inItems"] = ["gtqtcore:part@32767"]
        self.assertEqual(3, self.report()["reachability"]["firedEdges"])
        second["inFluids"] = ["steam"]
        self.assertEqual(1, self.report()["reachability"]["firedEdges"])
        second["inItems"] = []
        second["inFluids"] = []
        self.assertEqual(1, self.report()["reachability"]["skippedEdges"]["noInputs"])

    def test_two_alternatives_cannot_satisfy_a_second_required_slot(self):
        craft = self.snapshot["craftingRecipes"]["recipes"][0]
        craft["inItems"] = ["minecraft:log", "gtqtcore:part@2"]
        craft["itemAlternatives"] = [["minecraft:log", "minecraft:planks"], ["gtqtcore:part@2"]]
        self.assertEqual(0, self.report()["reachability"]["firedEdges"])
        craft["itemAlternatives"][1].append("minecraft:log")
        self.assertEqual(3, self.report()["reachability"]["firedEdges"])
        craft["unresolvedInputs"] = 1
        bfs = self.report()["reachability"]
        self.assertEqual(0, bfs["firedEdges"])
        self.assertEqual(1, bfs["skippedEdges"]["unresolvedInputs"])

    def test_missing_bucket_fluid_and_task_fluid_use_live_fluid_keys(self):
        self.quests["questDatabase:9"]["1:10"]["tasks:9"] = {"0:10": {
            "requiredItems:9": {"0:10": {"id:8": "forge:bucketfilled", "tag:10": {"FluidName:8": "missing"}}},
            "requiredFluids:9": {"0:10": {"FluidName:8": "water"}, "1:10": {"FluidName:8": "gone"}},
        }}
        self.snapshot["registeredItems"].append("forge:bucketfilled")
        bq = self.report()["betterQuesting"]
        self.assertEqual(["gone", "missing"], bq["unregisteredFluids"])
        self.assertEqual(2, bq["referenceCounts"]["unregisteredFluid"])
        self.assertNotIn("forge:bucketfilled", bq["unregisteredItems"])

    def test_embedded_texture_stack_is_an_item_but_hunt_target_is_not(self):
        tasks = self.quests["questDatabase:9"]["0:10"]["tasks:9"]
        tasks["0:10"]["requiredItems:9"]["0:10"] = {
            "id:8": "tconstruct:tooltables", "tag:10": {"textureBlock:10": {"id:8": "retired:planks"}}}
        tasks["1:10"] = {"taskID:8": "bq_standard:hunt", "targetNBT:10": {"id:8": "minecraft:zombie"}}
        self.snapshot["registeredItems"].append("tconstruct:tooltables")
        bq = self.report()["betterQuesting"]
        self.assertEqual(["retired:planks"], bq["unregisteredItems"])
        self.assertEqual("tconstruct:tooltables", bq["referenceIssues"][0]["container"])


if __name__ == "__main__":
    unittest.main()
