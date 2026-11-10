"""Offline check for the five scoped GTSW steam part models: the two addon process hatches, the
two native GTCEu steam item buses, and the scoped GTCEu steam power hatch. The power hatch gateway
lives in the addon's required client builtin pack, so active resources resolve from that pack, then
the plain addon assets, then the supplied GTM jar. ``--gtm`` supplies the authoritative native
models/textures; ``--gtsw-mods`` optionally cross-checks the reference client.
"""
import argparse
import copy
import json
import zipfile
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets"
PACK = ROOT / "src/main/resources/resourcepacks/steam_part_models"
PACK_ASSETS = PACK / "assets"
MOD, GTM = "stellar_quantum_steam", "gtceu"
PART = "gtceu:block/machine/template/part/hatch_machine_emissive"
RING = "gtceu:block/machine/template/part/hatch_machine_emissive_color_ring"
PRIVATE = "stellar_quantum_steam:block/machine/template/steam_power_hatch"
POWER_ASSET = "gtceu/models/block/machine/steam_input_hatch.json"
FACINGS = ("down", "east", "north", "south", "up", "west")
PARTS = (
    (f"{MOD}:steam_import_hatch", "lv_input_hatch", True),
    (f"{MOD}:steam_export_hatch", "lv_output_hatch", True),
    ("gtceu:steam_input_bus", "steam_input_bus", False),
    ("gtceu:steam_output_bus", "steam_output_bus", False),
    ("gtceu:steam_input_hatch", "steam_input_hatch", False),
)
REFERENCE_TEXTURES = tuple(
    [f"gtceu/textures/block/overlay/machine/{name}" for name in (
        "overlay_item_hatch_input", "overlay_item_hatch_output", "overlay_fluid_hatch_input",
        "overlay_fluid_hatch_output", "overlay_pipe", "overlay_pipe_in_emissive",
        "overlay_pipe_out_emissive")]
    + ["gtceu/textures/block/cover/pump"]
    + [f"gtceu/textures/block/casings/steam/{casing}/{face}"
       for casing in ("bronze", "steel") for face in ("bottom", "side", "top")]
    + [f"gtceu/textures/block/casings/voltage/lv/{face}" for face in ("bottom", "side", "top")])

def need(condition, message):
    if not condition:
        raise SystemExit(f"FAIL: {message}")

def jar_bytes(jar, path):
    try:
        return jar.read("assets/" + path)
    except KeyError:
        return None

def asset_bytes(path, gtm):
    # Active resources: the scoped builtin pack wins over plain addon assets, which win over GTM.
    for root in (PACK_ASSETS, ASSETS):
        local = root / path
        if local.is_file():
            return local.read_bytes()
    return jar_bytes(gtm, path)

def asset_json(path, gtm):
    data = asset_bytes(path, gtm)
    need(data is not None, f"missing asset {path}")
    return json.loads(data.decode("utf-8"))

def jar_json(jar, path):
    data = jar_bytes(jar, path)
    need(data is not None, f"missing jar asset {path}")
    return json.loads(data.decode("utf-8"))

def check_variants(document, label, flag, casings, overlay, emissive, pipe, parent=None):
    states = {f"is_formed={f},{flag}={v}" for f in ("false", "true") for v in ("false", "true")}
    variants = document["variants"]
    need(document["replaceable_textures"] == ["bottom", "top", "side"],
         f"{label}: bottom/top/side must stay replaceable")
    need(set(variants) == states, f"{label}: expected the four {flag} variants")
    for key, variant in variants.items():
        model, textures = variant["model"], variant["model"]["textures"]
        casing = casings[key.rsplit("=", 1)[1]]
        for face in ("bottom", "side", "top"):
            need(textures.get(face) == f"gtceu:block/casings/{casing}/{face}",
                 f"{label} {key}: {face} hull texture")
        for name, expected in (("overlay", overlay), ("overlay_emissive", emissive)):
            if expected:
                need(textures.get(name) == f"gtceu:block/overlay/machine/{expected}",
                     f"{label} {key}: {name}")
        need("overlay_pipe" not in textures if pipe is None else textures.get("overlay_pipe") == pipe,
             f"{label} {key}: pipe overlay")
        if parent:
            need(model.get("parent") == parent, f"{label} {key}: parent")
        elif flag == "is_painted":
            need(model.get("parent") == (RING if key.endswith("is_painted=true") else PART),
                 f"{label} {key}: paint parent")
    for value in ("false", "true"):
        plain = variants.get(f"is_formed=false,{flag}={value}", {}).get("model")
        formed = variants.get(f"is_formed=true,{flag}={value}", {}).get("model")
        need(plain is not None and plain == formed, f"{label}: forming must not change {flag}={value}")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gtm", required=True, type=Path, help="GTCEu jar used as the native source")
    parser.add_argument("--gtsw-mods", type=Path, help="optional GTSW reference mods directory")
    args = parser.parse_args()
    need(args.gtm.is_file(), f"GTM jar not found: {args.gtm}")
    try:
        gtm = zipfile.ZipFile(args.gtm)
    except (OSError, zipfile.BadZipFile) as error:
        raise SystemExit(f"FAIL: cannot read GTM jar {args.gtm}: {error}")
    models = []

    # Process hatches use the native LV fluid hatch; buses must stay native and untouched.
    for name, native, addon, casing, overlay, emissive in (
        ("steam_import_hatch", "lv_input_hatch", True, "voltage/lv",
         "overlay_fluid_hatch_input", "overlay_pipe_in_emissive"),
        ("steam_export_hatch", "lv_output_hatch", True, "voltage/lv",
         "overlay_fluid_hatch_output", "overlay_pipe_out_emissive"),
        ("steam_input_bus", "steam_input_bus", False, "steam/bronze",
         "overlay_item_hatch_input", "overlay_pipe_in_emissive"),
        ("steam_output_bus", "steam_output_bus", False, "steam/bronze",
         "overlay_item_hatch_output", "overlay_pipe_out_emissive"),
    ):
        path = f"{MOD}/models/block/machine/{name}.json" if addon else f"gtceu/models/block/machine/{name}.json"
        expected = jar_json(gtm, f"gtceu/models/block/machine/{native}.json")
        if addon:
            expected["machine"] = f"{MOD}:{name}"
        else:
            need(not (ASSETS / path).is_file(), f"{name}: native model must not be overridden")
        actual = asset_json(path, gtm)
        need(actual == expected, f"{name}: model must match native {native}"
                                 + (" with only the addon id changed" if addon else " unchanged"))
        check_variants(actual, name, "is_painted", {"false": casing, "true": casing}, overlay, emissive,
                       None if addon else "gtceu:block/overlay/machine/overlay_pipe")
        models.append(actual)

    # The overriding gateway ships only in the embedded required client builtin pack; the base
    # addon assets must not keep a duplicate that would lose Forge's combined mod_resources merge.
    pack_files = {path.relative_to(PACK).as_posix() for path in PACK.rglob("*") if path.is_file()}
    need(pack_files == {"pack.mcmeta", f"assets/{POWER_ASSET}"},
         "steam_part_models pack must contain exactly pack.mcmeta and assets/"
         f"{POWER_ASSET}, got {sorted(pack_files)}")
    need(not (ASSETS / POWER_ASSET).is_file(),
         "steam_input_hatch: base addon assets must not duplicate the embedded pack gateway")
    meta = json.loads((PACK / "pack.mcmeta").read_text("utf-8"))["pack"]
    need(meta.get("pack_format") == 15, "steam_part_models pack.mcmeta needs client pack_format 15")
    need(isinstance(meta.get("description"), str) and meta["description"].strip(),
         "steam_part_models pack.mcmeta needs a plain English description")

    # Scoped steam power hatch: native gateway, every variant parent replaced by the addon parent.
    expected = copy.deepcopy(jar_json(gtm, POWER_ASSET))
    for variant in expected["variants"].values():
        variant["model"]["parent"] = PRIVATE
    actual = asset_json(POWER_ASSET, gtm)
    need(actual == expected, "steam_input_hatch: scoped gateway must equal native with the private parent")
    check_variants(actual, "steam_input_hatch", "steel",
                   {"false": "steam/bronze", "true": "steam/steel"}, None, None, None, PRIVATE)
    models.append(actual)

    # Six native facing angles and item parent, with the full model id substituted.
    native_blockstate = jar_json(gtm, "gtceu/blockstates/steam_input_bus.json")
    for block_id, native_name, addon in PARTS:
        namespace, name = block_id.split(":")
        model_id = f"{namespace}:block/machine/{name}"
        blockstate_path, item_path = f"{namespace}/blockstates/{name}.json", f"{namespace}/models/item/{name}.json"
        if not addon:
            need(not (ASSETS / blockstate_path).is_file(), f"{block_id}: native blockstate override")
            need(not (ASSETS / item_path).is_file(), f"{block_id}: native item model override")
        expected_blockstate = copy.deepcopy(native_blockstate)
        for variant in expected_blockstate["variants"].values():
            variant["model"] = model_id
        need(asset_json(blockstate_path, gtm) == expected_blockstate,
             f"{block_id}: blockstate must keep the native six facing angles")
        expected_item = jar_json(gtm, f"gtceu/models/item/{native_name}.json")
        expected_item["parent"] = model_id
        need(asset_json(item_path, gtm) == expected_item, f"{block_id}: item model must parent {model_id}")

    # Private power parent: native tinted cube plus the reference close/enlarged pump plane.
    private = asset_json(f"{MOD}/models/block/machine/template/steam_power_hatch.json", gtm)
    need(private["parent"] == "gtceu:block/cube/tinted/bottom_top"
         and private["textures"] == {"overlay": "gtceu:block/cover/pump", "particle": "#side"},
         "private power parent base/textures")
    cube = next((e for e in private["elements"]
                 if e.get("from") == [0, 0, 0] and e.get("to") == [16, 16, 16]), None)
    need(cube is not None, "private power parent needs one 0..16 hull cube")
    for direction, texture in {"down": "#bottom", "up": "#top", "north": "#side",
                               "south": "#side", "west": "#side", "east": "#side"}.items():
        face = cube["faces"].get(direction, {})
        need(face.get("texture") == texture and face.get("tintindex") == 1,
             f"private power parent hull {direction} face")
    pump_plane = next((e for e in private["elements"] if e.get("from") == [-0.002, -0.002, -0.002]), None)
    need(pump_plane is not None and pump_plane.get("to") == [16.002, 16.002, -0.002],
         "private power parent needs the close/enlarged pump plane")
    need(pump_plane.get("faces") == {"north": {"uv": [0, 0, 16, 16], "texture": "#overlay",
                                               "cullface": "north"}}, "pump plane north face")

    # Concrete textures listed by the known variant models, plus animated pump/emissive metadata.
    required = {value for document in models for variant in document["variants"].values()
                for value in variant["model"].get("textures", {}).values()
                if isinstance(value, str) and value.startswith("gtceu:")}
    for texture in sorted(required):
        path = "gtceu/textures/" + texture.split(":", 1)[1] + ".png"
        need(asset_bytes(path, gtm) is not None, f"missing texture {texture}")
        if texture.endswith("_emissive"):
            need(asset_bytes(path + ".mcmeta", gtm) is not None, f"missing animation metadata for {texture}")
    pump = "gtceu/textures/block/cover/pump.png"
    need(asset_bytes(pump, gtm) and asset_bytes(pump + ".mcmeta", gtm), "missing pump sprite/animation")
    need(not (ASSETS / pump).is_file() and not (ASSETS / (pump + ".mcmeta")).is_file(),
         "product must not copy GTMoreMachine pump art")
    for shared in ("gtceu/models/block/overlay/front.json", "gtceu/models/block/machine/part/steam_hatch.json"):
        need(not (ASSETS / shared).is_file(), f"product must not override shared asset {shared}")

    if args.gtsw_mods:
        mods = args.gtsw_mods
        reference_path, gtmm_path = mods / "gtceu-1.20.1-7.4.1.jar", mods / "gtmoremachine-1.20.1-1.6.0.jar"
        need(reference_path.is_file() and gtmm_path.is_file(), f"missing reference jars in {mods}")
        with zipfile.ZipFile(reference_path) as reference, zipfile.ZipFile(gtmm_path) as gtmm:
            for path in REFERENCE_TEXTURES:
                need(jar_bytes(reference, path + ".png") == jar_bytes(gtm, path + ".png"),
                     f"reference PNG differs: {path}")
                mcmeta = path + ".png.mcmeta"
                if jar_bytes(reference, mcmeta) is not None or jar_bytes(gtm, mcmeta) is not None:
                    need(jar_bytes(reference, mcmeta) == jar_bytes(gtm, mcmeta),
                         f"reference animation differs: {path}")
            for name in ("lv_input_hatch", "lv_output_hatch", "steam_input_bus",
                         "steam_output_bus", "steam_input_hatch"):
                path = f"gtceu/models/block/machine/{name}.json"
                need(jar_json(reference, path) == jar_json(gtm, path), f"reference model differs: {name}")
            for path in ("gtceu/models/block/machine/part/steam_hatch.json",
                         "gtceu/models/block/overlay/front.json"):
                need(jar_json(reference, path) == jar_json(gtm, path), f"reference template differs: {path}")
            need(jar_json(gtmm, "gtceu/models/block/machine/part/steam_hatch.json")
                 == jar_json(gtm, "gtceu/models/block/machine/part/steam_hatch.json"),
                 "reference GTMoreMachine steam hatch template differs")
            reference_plane = next((e for e in jar_json(gtmm, "gtceu/models/block/overlay/front.json")["elements"]
                                    if e.get("from") == [-0.002, -0.002, -0.002]), None)
            need(reference_plane is not None and reference_plane == pump_plane,
                 "private power parent must reproduce the reference pump plane geometry")

    print("PASS: 5 steam part models validated "
          "(2 addon process hatches, 2 native steam item buses, scoped gtceu:steam_input_hatch)")


if __name__ == "__main__":
    main()
