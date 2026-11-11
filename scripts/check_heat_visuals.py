"""Check pipe pixel density, rubber coverage and heat-source and formed combustor models in a built player JAR."""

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


def check_combustor_model(archive, gtm, name, shell, controller):
    machine = read_model(archive, f"{MOD}:block/machine/{name}")
    assert machine["machine"] == f"{MOD}:{name}", f"machine id mismatch for {name}"
    assert machine["texture_overrides"]["all"] == shell, f"texture_overrides mismatch for {name}"
    assert machine["variants"], f"no variants for {name}"
    for state, variant in machine["variants"].items():
        assert variant["model"]["textures"]["all"] == controller, (
            f"{name} {state} should use {controller} on the controller")
    for sprite in {controller, shell}:
        gtm.getinfo(f"assets/gtceu/textures/{sprite.split(':')[1]}.png")
    return machine


def check_combustor_parts(archive, gtm):
    solid = "gtceu:block/casings/solid/machine_casing_"
    pipe = "gtceu:block/casings/pipe/machine_casing_"
    fire = "gtceu:block/casings/firebox/machine_casing_firebox_"
    industrial = {
        "large_bronze_combustor": ("bronze_plated_bricks", None),
        "large_steel_combustor": ("solid_steel", None),
        "large_titanium_combustor": ("stable_titanium", None),
        "large_tungstensteel_combustor": ("robust_tungstensteel", None),
        "combustion_combustor": ("stable_titanium", "engine_intake"),
        "extreme_combustion_combustor": ("robust_tungstensteel", "extreme_engine_intake"),
    }
    for name, (suffix, intake) in industrial.items():
        controller = pipe + intake if intake else solid + suffix
        check_combustor_model(archive, gtm, name, solid + suffix, controller)
    for pressure, suffix in (("low", "bronze_plated_bricks"), ("high", "solid_steel")):
        for fuel, box, metal in (("solid", "item_firebox", "bronze"), ("fluid", "fluid_firebox", "steel")):
            name = f"{pressure}_pressure_{fuel}_combustor"
            tank = f"{pressure}_pressure_tank"
            shell = solid + suffix
            machine = check_combustor_model(archive, gtm, name, shell, shell)
            renderers = [renderer for renderer in machine["dynamic_renders"]
                         if renderer["type"] == "gtceu:boiler_multi_parts"]
            assert len(renderers) == 1, f"expected exactly one boiler renderer for {name}"
            for field, block, sprite in (
                ("casing_block", tank, shell),
                ("firebox_active", box, fire + metal),
                ("firebox_idle", box, fire + metal),
            ):
                assert renderers[0][field]["Name"] == f"{MOD}:{block}", f"{field} name mismatch for {name}"
                model = read_model(archive, f"{MOD}:block/{block}")
                for face in ("top", "side", "bottom"):
                    assert model["textures"][face] == sprite, f"{field} {face} texture mismatch for {name}"
                gtm.getinfo(f"assets/gtceu/textures/{sprite.split(':')[1]}.png")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("addon", type=Path)
    parser.add_argument("gtm", type=Path)
    args = parser.parse_args()
    with ZipFile(args.addon) as addon, ZipFile(args.gtm) as gtm:
        check_pipes(addon)
        check_sources(addon, gtm)
        check_combustor_parts(addon, gtm)
    print("Passed 10 pipe items, all six directions per pipe, 36 combustion/solar models and 10 multiblock combustor models.")
