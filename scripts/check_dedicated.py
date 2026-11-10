"""Run Forge restart, steam delivery restart, thermal heat-furnace restart, native HU chemistry
restart, wood-chain bioprocess restart, thermal ore/coke restart, evaporation/lava thermal restart,
boiler/drill utility restart, the always-on circuit/pressure multiplayer tracking baseline and the
isolated phenolic-trial tracking check in isolated worlds.

Every invocation creates fresh ``run/dedicatedChecks/check-*`` sessions with their own exchange,
world, logs, result files and port, so a CI rerun can never reuse an earlier server-ready marker or
PASS. The GameTest preparation recreates its named world on every launch for the same reason.
"""

import argparse
from contextlib import contextmanager, ExitStack
import json
import os
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time


ROOT = Path(__file__).resolve().parents[1]
PLAYER = {"name": "SQDedicatedTest", "uuid": "209574a5-f078-3586-87ee-bccf0b898a3c"}
TIMEOUT = 360


@contextmanager
def exclusive_server(directory):
    """Two runners must not share the same Forge instance's configuration and logs."""
    directory.mkdir(parents=True, exist_ok=True)
    with (directory / ".gtsteam-test.lock").open("a+b") as lock:
        lock.seek(0)
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as error:
            raise RuntimeError(f"Another test is using {directory}") from error
        yield


def prepare_server(directory):
    eula = directory / "eula.txt"
    if not eula.exists():
        eula.write_text("# https://aka.ms/MinecraftEULA\neula=false\n", encoding="utf-8")
    if "eula=true" not in eula.read_text(encoding="utf-8").splitlines():
        raise RuntimeError(f"Read the Minecraft EULA. If you accept it for this test server, set eula=true in {eula}")

    required = {"server-ip": "127.0.0.1", "online-mode": "false", "white-list": "true",
                "max-players": "1", "enable-rcon": "false", "enable-query": "false"}
    properties = directory / "server.properties"
    if not properties.exists():
        defaults = dict(required, **{"level-type": "minecraft:flat", "generate-structures": "false",
                                     "view-distance": "3", "simulation-distance": "3", "spawn-protection": "0"})
        properties.write_text("".join(f"{k}={v}\n" for k, v in defaults.items()), encoding="ascii")
    actual = dict(line.split("=", 1) for line in properties.read_text(encoding="latin-1").splitlines()
                  if "=" in line and not line.startswith(("#", "!")))
    if any(actual.get(k) != v for k, v in required.items()):
        raise RuntimeError(f"Expected a loopback-only, single-player whitelisted test server in {properties}")
    whitelist = directory / "whitelist.json"
    if not whitelist.exists():
        whitelist.write_text(json.dumps([PLAYER]), encoding="utf-8")
    if json.loads(whitelist.read_text(encoding="utf-8-sig")) != [PLAYER]:
        raise RuntimeError(f"Expected only {PLAYER['name']} in the test server whitelist: {whitelist}")


def stop_tree(process):
    if process.poll() is not None:
        return
    if os.name == "nt":
        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    else:
        os.killpg(process.pid, signal.SIGKILL)
    process.wait(timeout=30)


def launch(stack, java, session, server_dir, port, scenario, *extra_properties):
    task = "runClient" if scenario == "tracking-client" else "runServer"
    log = stack.enter_context((session / f"{scenario}.log").open("wb"))
    args = [java, "-cp", str(ROOT / "gradle/wrapper/gradle-wrapper.jar"),
            "org.gradle.wrapper.GradleWrapperMain", "--offline", "--no-daemon", "--console=plain", task,
            f"-PdedicatedScenario={scenario}", f"-PdedicatedRun={session}",
            f"-PdedicatedPort={port}", f"-PdedicatedServerDir={server_dir}", *extra_properties]
    if scenario == "tracking-client" and sys.platform.startswith("linux") and shutil.which("xvfb-run"):
        args = ["xvfb-run", "-a", *args]
    process = subprocess.Popen(args, cwd=ROOT, stdin=subprocess.DEVNULL, stdout=log,
                               stderr=subprocess.STDOUT, start_new_session=os.name != "nt")
    stack.callback(stop_tree, process)
    print(f"Started {scenario}, log {log.name}", flush=True)
    return process


def finished(process, session, scenario):
    code = process.poll()
    if code is None:
        return False
    report = session / f"{scenario}.txt"
    text = report.read_text(encoding="utf-8").strip() if report.exists() else "(no test result)"
    if code != 0 or not text or text.splitlines()[-1] != "PASS":
        raise RuntimeError(f"{scenario} exited with {code}: {text}\n"
                           f"See {session / (scenario + '.log')}")
    return True


def wait_for(description, predicate):
    deadline = time.monotonic() + TIMEOUT
    while not predicate():
        if time.monotonic() > deadline:
            raise RuntimeError(f"Timed out waiting for {description}")
        time.sleep(0.25)


def allocate_session(results, exclude_ports=()):
    """Create a fresh isolated run directory with its own exchange, worlds, client config and port."""
    session = Path(tempfile.mkdtemp(prefix="check-", dir=results))
    (session / "exchange").mkdir()
    for world in ("restart", "steam-delivery", "thermal", "chemistry", "tracking",
                  "coal-tower", "coal-cracking", "brewing", "fermenter", "coke-oven",
                  "thermal-centrifuge", "evaporation-pond", "lava-furnace", "steam-boiler",
                  "fluid-drill"):
        server_config = session / "worlds" / world / "serverconfig"
        server_config.mkdir(parents=True)
        (server_config / "forge-server.toml").write_text(
            "[server]\nadvertiseDedicatedServerToLan = false\n", encoding="utf-8")
    (session / "client/config").mkdir(parents=True)
    (session / "client/config/fml.toml").write_text(
        "versionCheck = false\nearlyWindowControl = false\n", encoding="utf-8")
    (session / "client/options.txt").write_text(
        "pauseOnLostFocus:false\nonboardAccessibility:false\nskipMultiplayerWarning:true\n",
        encoding="utf-8")
    while True:
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        if port not in exclude_ports:
            return session, port


# The circuit replacement and the bronze pressure line are permanently installed product features
# and take no switch at all. The phenolic trial is the only product switch: its dedicated server
# receives -PphenolicTrial=true for its own suite, while the tracking client never receives a
# product switch and learns every synced state from the server.
PRODUCTION_FLAGS = ("-PphenolicTrial", "-PcircuitTrial", "-PbronzePressureTrial",
                    "-Dstellar_quantum_steam.")


def require_unflagged(arguments, side, allow_phenolic=False):
    """Reject product switches on a process that must stay unflagged.

    The tracking client always stays unflagged. The phenolic suite's dedicated server may receive
    exactly its own one production switch; the baseline server must receive none, because the
    installed features it verifies need no switch.
    """
    leaked = []
    for argument in arguments:
        if not argument.startswith(PRODUCTION_FLAGS):
            continue
        if allow_phenolic and argument == "-PphenolicTrial=true":
            continue
        leaked.append(argument)
    if leaked:
        raise RuntimeError(f"Production trial flags leaked into the unflagged {side}: {leaked}")


def run_tracking_suite(java, session, server_dir, port, phenolic=False):
    """Run the one-client handshake in a session created only for this tracking run.

    The baseline and phenolic suites never share an exchange directory, world, log, result file or
    port, so an old server-ready or PASS file cannot satisfy the handshake. The baseline server and
    client are both unflagged: the circuit replacement and bronze pressure line are verified as
    permanently installed product features. The phenolic server additionally carries
    ``-PphenolicTrial=true``, and both sides receive only the separate expectation signal.
    """
    tracking_property = f"-PdedicatedPhenolicTracking={'true' if phenolic else 'false'}"
    server_properties = [tracking_property]
    if phenolic:
        server_properties.append("-PphenolicTrial=true")
    client_properties = [tracking_property]
    require_unflagged(client_properties, "tracking client")
    require_unflagged(server_properties,
                      "phenolic tracking server" if phenolic else "baseline tracking server",
                      allow_phenolic=phenolic)
    with ExitStack() as stack:
        server = launch(stack, java, session, server_dir, port, "tracking-server",
                        *server_properties)
        def ready():
            if finished(server, session, "tracking-server"):
                raise RuntimeError("Tracking server stopped before the client joined")
            return (session / "exchange/server-ready").is_file()
        wait_for("the tracking server to form its machine", ready)
        client = launch(stack, java, session, server_dir, port, "tracking-client",
                        *client_properties)
        def both_finished():
            server_done = finished(server, session, "tracking-server")
            client_done = finished(client, session, "tracking-client")
            return server_done and client_done
        wait_for("both tracking results and process exits", both_finished)


def run_suite(suite, server_dir):
    java = Path(os.environ["JAVA_HOME"], "bin", "java") if "JAVA_HOME" in os.environ else shutil.which("java")
    if not java:
        raise RuntimeError("Set JAVA_HOME to a JDK 17 installation")
    results = ROOT / "run/dedicatedChecks"
    results.mkdir(parents=True, exist_ok=True)
    session = port = None
    if suite not in ("phenolic-tracking",):
        session, port = allocate_session(results)
        print(f"Isolated run: {session}", flush=True)
    if suite in ("restart", "all"):
        for scenario in ("restart-save", "restart-resume"):
            with ExitStack() as stack:
                server = launch(stack, java, session, server_dir, port, scenario)
                wait_for(scenario, lambda: finished(server, session, scenario))
                if not (session / "worlds/restart/level.dat").is_file():
                    raise RuntimeError("Dedicated server did not save the restart fixture in this run's world")
    if suite in ("steam-delivery-restart", "all"):
        # Two real JVMs on one isolated flat world. The save JVM runs the shipped steam centrifuge
        # with the real 1,280 mB butane -> 1,480 mB LPG / 378 mB steam batch, blocks the only fluid
        # output with water at progress 1/7, waits beyond the paid batch, and halts with the outlet
        # still blocked. The resume JVM checks the restored water/steam/butane and pending state
        # before its first machine tick, waits for the real port reattachment, keeps the outlet
        # blocked for twenty further formed ticks, drains the water once, and requires the exact
        # 1,480 mB LPG to arrive with no new input or steam and no duplicate during a forty-tick hold.
        for scenario in ("steam-delivery-restart-save", "steam-delivery-restart-resume"):
            with ExitStack() as stack:
                server = launch(stack, java, session, server_dir, port, scenario)
                wait_for(scenario, lambda: finished(server, session, scenario))
                if not (session / "worlds/steam-delivery/level.dat").is_file():
                    raise RuntimeError("Dedicated server did not save the steam-delivery fixture in this run's world")
    if suite in ("thermal-restart", "all"):
        # Two real JVMs on the same isolated world: the first halts mid-recipe and saves, the second
        # verifies the restored heat/fuel/recipe state before its first machine tick, then finishes.
        for scenario in ("thermal-restart-save", "thermal-restart-resume"):
            with ExitStack() as stack:
                server = launch(stack, java, session, server_dir, port, scenario)
                wait_for(scenario, lambda: finished(server, session, scenario))
                if not (session / "worlds/thermal/level.dat").is_file():
                    raise RuntimeError("Dedicated server did not save the thermal fixture in this run's world")
    if suite in ("thermal-chemistry-restart", "all"):
        # Two real JVMs: the first preheats a real high pressure combustor with actual coal, forms
        # the heat chemical reactor on its 873 K output hatch, runs the manager's native HU acid
        # route and halts around twenty working ticks. The second verifies the persisted block
        # entity/heat/material state before its first machine tick, then finishes the same batch.
        for scenario in ("thermal-chemistry-restart-save", "thermal-chemistry-restart-resume"):
            with ExitStack() as stack:
                server = launch(stack, java, session, server_dir, port, scenario)
                wait_for(scenario, lambda: finished(server, session, scenario))
                if not (session / "worlds/chemistry/level.dat").is_file():
                    raise RuntimeError("Dedicated server did not save the native HU chemistry fixture in this run's world")
    if suite in ("coal-chemistry-restart", "all"):
        # Four real JVMs on two isolated coal-chain worlds: the tower pair preheats a real high
        # pressure combustor, distills eight real coal at 873 K, halts around twenty working ticks
        # and finishes the same batch after the restart; the cracking pair does the same with
        # 1000 mB coal tar plus 1000 mB steam cracked into synthesis gas.
        for world, scenarios in (("coal-tower", ("coal-tower-restart-save", "coal-tower-restart-resume")),
                                 ("coal-cracking", ("coal-cracking-restart-save", "coal-cracking-restart-resume"))):
            for scenario in scenarios:
                with ExitStack() as stack:
                    server = launch(stack, java, session, server_dir, port, scenario)
                    wait_for(scenario, lambda: finished(server, session, scenario))
                    if not (session / "worlds" / world / "level.dat").is_file():
                        raise RuntimeError(f"Dedicated server did not save the {world} fixture in this run's world")
    if suite in ("wood-bioprocess-restart", "all"):
        # Four real JVMs on two isolated wood-chain worlds: the brewing pair runs the native
        # biomass-from-sapling brew at one parallel (324 ticks at 873 K, 473 K requirement) beside
        # a side-fed high pressure combustor; the fermenter pair runs native fermented-biomass at
        # sixteen parallels (60 ticks, 473 K requirement). Both halt around twenty working ticks
        # and finish the same batch after the restart.
        for world, scenarios in (("brewing", ("heat-brewing-vat-restart-save",
                                             "heat-brewing-vat-restart-resume")),
                                 ("fermenter", ("heat-fermenter-restart-save",
                                                "heat-fermenter-restart-resume"))):
            for scenario in scenarios:
                with ExitStack() as stack:
                    server = launch(stack, java, session, server_dir, port, scenario)
                    wait_for(scenario, lambda: finished(server, session, scenario))
                    if not (session / "worlds" / world / "level.dat").is_file():
                        raise RuntimeError(f"Dedicated server did not save the {world} fixture in this run's world")
    if suite in ("thermal-ore-coke-restart", "all"):
        # Four real JVMs on two isolated ore/coke worlds: the coke-oven pair runs the native
        # 500-tick / 0-EU cactus recipe at four parallels (202 ticks / 7 HU/t / 473 K) beside a
        # preheated high pressure combustor; the thermal-centrifuge pair runs the native iron
        # crushed-ore recipe at one parallel (162 ticks / 7 HU/t / 473 K) with its 1/3 chanced
        # byproduct resolved from the persisted GTM chance cache. Both halt around twenty working
        # ticks and finish the same batch after the restart.
        for world, scenarios in (("coke-oven", ("heat-coke-oven-restart-save",
                                                "heat-coke-oven-restart-resume")),
                                 ("thermal-centrifuge", ("heat-thermal-centrifuge-restart-save",
                                                         "heat-thermal-centrifuge-restart-resume"))):
            for scenario in scenarios:
                with ExitStack() as stack:
                    server = launch(stack, java, session, server_dir, port, scenario)
                    wait_for(scenario, lambda: finished(server, session, scenario))
                    if not (session / "worlds" / world / "level.dat").is_file():
                        raise RuntimeError(f"Dedicated server did not save the {world} fixture in this run's world")
    if suite in ("thermal-evaporation-lava-restart", "all"):
        # Four real JVMs on two isolated worlds: the pond pair runs the native 200-tick / 30 HU/t /
        # 573 K salt-water recipe at sixteen parallels under a real high pressure combustor whose
        # LV output hatch clips it to 673 K (four chance entries -> exactly 32 salt); the lava pair runs
        # the native 1000-tick / 10 HU/t / 473 K stone-dust recipe at four parallels under a real
        # high pressure combustor at 873 K (810 ticks / 40 HU/t, exactly 4000 mB lava). Both halt
        # around twenty working ticks and finish the same batch after the restart.
        for world, scenarios in (("evaporation-pond", ("heat-evaporation-pond-restart-save",
                                                       "heat-evaporation-pond-restart-resume")),
                                 ("lava-furnace", ("heat-lava-furnace-restart-save",
                                                   "heat-lava-furnace-restart-resume"))):
            for scenario in scenarios:
                with ExitStack() as stack:
                    server = launch(stack, java, session, server_dir, port, scenario)
                    wait_for(scenario, lambda: finished(server, session, scenario))
                    if not (session / "worlds" / world / "level.dat").is_file():
                        raise RuntimeError(f"Dedicated server did not save the {world} fixture in this run's world")
    if suite in ("thermal-utility-restart", "all"):
        # Four real JVMs on two isolated worlds. The boiler pair preheats a real high pressure
        # combustor to 873 K, forms the shipped boiler, warms its internal temperature to 873 K,
        # fills both real outputs so every generated mB is vented, saves mid-cycle and finishes
        # the exact saved cycle after the restart. The drill pair preheats one real lead coal
        # source to 673 K / 2048 HU, restores the shipped west heat port to casing, installs a
        # down-facing natural heat hatch above the source, installs the native OIL saved-data
        # vein and saves at progress 7..10 before completing the operation after the restart.
        for world, scenarios in (("steam-boiler", ("heat-steam-boiler-restart-save",
                                                   "heat-steam-boiler-restart-resume")),
                                 ("fluid-drill", ("heat-fluid-drill-restart-save",
                                                  "heat-fluid-drill-restart-resume"))):
            for scenario in scenarios:
                with ExitStack() as stack:
                    server = launch(stack, java, session, server_dir, port, scenario)
                    wait_for(scenario, lambda: finished(server, session, scenario))
                    if not (session / "worlds" / world / "level.dat").is_file():
                        raise RuntimeError(f"Dedicated server did not save the {world} fixture in this run's world")
    if suite in ("tracking", "all"):
        # One dedicated server and one real graphical client. Both processes are unflagged: the
        # circuit replacement and the bronze pressure line are permanently installed product
        # features, so the server publishes their installed recipe maps and its real ejector
        # pressure witness, and the client receives them only through the normal network sync.
        run_tracking_suite(java, session, server_dir, port)
    if suite in ("phenolic-tracking", "all"):
        # The phenolic trial is a second, entirely independent session: its own exchange, world,
        # logs, results and port, so it can never observe the baseline's leftovers. Only its
        # dedicated server receives -PphenolicTrial=true; its client stays unflagged.
        phenolic_session, phenolic_port = allocate_session(
            results, exclude_ports={p for p in (port,) if p is not None})
        print(f"Isolated phenolic-tracking run: {phenolic_session}", flush=True)
        run_tracking_suite(java, phenolic_session, server_dir, phenolic_port, phenolic=True)
        if session is None:
            session = phenolic_session
    print(f"PASS: {suite} ({session})")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("suite", choices=["restart", "steam-delivery-restart",
                                          "thermal-restart", "thermal-chemistry-restart",
                                          "coal-chemistry-restart", "wood-bioprocess-restart",
                                          "thermal-ore-coke-restart",
                                          "thermal-evaporation-lava-restart",
                                          "thermal-utility-restart", "tracking",
                                          "phenolic-tracking", "all"], default="all",
                        nargs="?")
    parser.add_argument("--server-dir", type=Path, default=ROOT / "run/dedicatedTestServer",
                        help="dedicated test instance with its own EULA, whitelist and configuration")
    args = parser.parse_args()
    try:
        server_dir = args.server_dir.resolve()
        with exclusive_server(server_dir):
            prepare_server(server_dir)
            run_suite(args.suite, server_dir)
    except (OSError, ValueError, RuntimeError) as error:
        sys.exit(str(error))
