"""Check pipe pixel density, rubber coverage and heat-source models in a built player JAR."""

import argparse
import itertools
import json
from pathlib import Path
from zipfile import ZipFile


MOD = "stellar_quantum_steam"
ROOT = f"assets/{MOD}/"
DIRECTIONS = {"north", "south", "east", "west", "up", "down"}
ARM_ROTATIONS = {
    "north": (0, 0), "east": (0, 90), "south": (0, 180), "west": (0, 270),
    "up": (270, 0), "down": (90, 0),
}


def read_model(archive, identifier):
    namespace, path = identifier.split(":")
    return json.loads(archive.read(f"assets/{namespace}/models/{path}.json"))


def check_surface(element, bounds, faces):
    assert (element["from"], element["to"]) == bounds
    assert set(element["faces"]) == faces
    for face in element["faces"].values():
        # With no explicit UV, vanilla uses the face's subrectangle in block coordinates.
        assert face["texture"] == "#surface" and "uv" not in face and "rotation" not in face


def check_pipes(archive):
    for family, material in (("ordinary", "copper"), ("insulated", "rubber")):
        parent = f"{MOD}:block/copper_heat_pipe/{family}/base"
        surface = read_model(archive, parent)["textures"]
        assert surface == {"surface": f"{MOD}:block/heat_pipe/{material}", "particle": "#surface"}
        assert archive.read(f"{ROOT}textures/block/heat_pipe/{material}.png").startswith(b"\x89PNG")
        for tier, width in (("single", 4), ("double", 6), ("quadruple", 8), ("octal", 10), ("hex", 12)):
            low = (16 - width) // 2
            high = 16 - low
            name = ("insulated_" if family == "insulated" else "") + "copper_heat_conductor_" + tier
            parts = json.loads(archive.read(ROOT + f"blockstates/{name}.json"))["multipart"]
            assert len(parts) == 7
            hub, = [part["apply"] for part in parts if "when" not in part]
            center = read_model(archive, hub["model"])
            assert center["parent"] == parent
            hub_element, = center["elements"]
            check_surface(hub_element, ([low] * 3, [high] * 3), DIRECTIONS)
            connections = {}
            for part in (part for part in parts if "when" in part):
                (direction, value), = part["when"].items()
                assert value == "true" and direction not in connections
                connections[direction] = part["apply"]
            assert set(connections) == DIRECTIONS
            for direction, model in connections.items():
                assert (model.get("x", 0), model.get("y", 0)) == ARM_ROTATIONS[direction]
                assert model.get("uvlock") is True
                arm = read_model(archive, model["model"])
                assert arm["parent"] == parent
                arm_element, = arm["elements"]
                check_surface(arm_element, ([low, low, 0], [high, high, low]), DIRECTIONS - {"south"})
                assert arm_element["faces"]["north"].get("cullface") == "north"
            item = read_model(archive, f"{MOD}:item/{name}")
            assert item["parent"] == parent
            item_element, = item["elements"]
            check_surface(item_element, ([0, low, low], [16, high, high]), DIRECTIONS)


def check_sources(archive, gtm):
    materials = ("lead", "bronze", "invar", "steel", "titanium", "chrome")
    plates = set()
    boiler = read_model(archive, f"{MOD}:block/heat_source/boiler")
    assert boiler["textures"]["top"] == "minecraft:block/copper_block"
    assert boiler["textures"]["collector"] == "gtceu:block/void"
    lids = [(part["to"][1], part["faces"]["up"]["texture"])
            for part in boiler["elements"] if "up" in part["faces"]]
    assert [texture for _, texture in sorted(lids)] == ["#top", "#collector"]

    for material, dense, fuel in itertools.product(materials, (False, True), ("coal", "lava", "solar")):
        name = ("dense_" if dense else "") + f"{fuel}_combustor_{material}"
        base = f"{MOD}:block/{name}"
        model_id = f"{MOD}:block/machine/{name}"
        facing = json.loads(archive.read(f"{ROOT}blockstates/{name}.json"))["variants"]
        assert {variant["model"] for variant in facing.values()} == {model_id}
        machine = read_model(archive, model_id)
        assert machine["machine"] == f"{MOD}:{name}"
        assert all(variant["model"]["parent"] == base for variant in machine["variants"].values())
        assert read_model(archive, f"{MOD}:item/{name}")["parent"] == f"{MOD}:block/machine/{name}"
        normal = read_model(archive, base)
        assert normal["parent"] == f"{MOD}:block/heat_source/boiler"
        textures = normal["textures"]
        hull = "bricked_steel" if dense else "bricked_bronze"
        assert "top" not in textures
        for side in ("side", "bottom"):
            assert textures[side] == f"gtceu:block/casings/steam/{hull}/{side}"
        face, overlay = ("collector", "top") if fuel == "solar" else ("front", "front")
        assert textures[face] == f"gtceu:block/generators/boiler/{fuel}/overlay_{overlay}"
        if fuel != "solar":
            assert "collector" not in textures
        expected = material + ("_dense" if dense else "")
        assert textures["plate"] == f"{MOD}:block/machines/heat_source/{expected}"
        for resource in textures.values():
            namespace, path = resource.split(":")
            (archive if namespace == MOD else gtm).getinfo(f"assets/{namespace}/textures/{path}.png")
        plates.add(archive.read(f"{ROOT}textures/block/machines/heat_source/{expected}.png"))
    assert len(plates) == 12


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("addon", type=Path)
    parser.add_argument("gtm", type=Path)
    args = parser.parse_args()
    with ZipFile(args.addon) as addon, ZipFile(args.gtm) as gtm:
        check_pipes(addon)
        check_sources(addon, gtm)
    print("Passed 10 pipe items, all six directions per pipe, and 36 combustion/solar models.")
