"""Verify native payloads against original user-supplied Fabric 26.2 clients.

Requires JDK 25+, a completed build, and PrismLauncher's cached Minecraft 26.2.
Only writes into target/compat; never changes installed mods or their settings.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import zipfile


def run_java_tool(tool, args, work):
    # Java argument files avoid Windows command-line limits and handle spaces.
    argfile = work / f"{tool}-args.txt"
    argfile.write_text("\n".join('"' + str(arg).replace("\\", "/").replace('"', '\\"') + '"'
                                   for arg in args), encoding="utf-8")
    subprocess.run([tool, "@" + str(argfile)], check=True, cwd=work)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prism-root", required=True, type=Path)
    parser.add_argument("--minimap-jar", required=True, type=Path)
    parser.add_argument("--worldmap-jar", required=True, type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parent.parent
    work = root / "target" / "compat"
    work.mkdir(parents=True, exist_ok=True)
    classes = root / "target" / "classes"
    if not (classes / "drqad/fairXaero/XaeroRules.class").is_file():
        parser.error("Build the plugin first (build.ps1 or mvn test package).")
    client_jars = (args.minimap_jar.resolve(), args.worldmap_jar.resolve())
    jars = list(client_jars)
    versions = {}
    for jar, expected_id in zip(client_jars, ("xaerominimap", "xaeroworldmap")):
        with zipfile.ZipFile(jar) as archive:
            metadata = json.loads(archive.read("fabric.mod.json"))
            if metadata["id"] != expected_id:
                parser.error(f"Expected {expected_id}, got {metadata['id']}")
            versions[expected_id] = {"version": metadata["version"],
                                     "sha256": hashlib.sha256(jar.read_bytes()).hexdigest()}
            if expected_id == "xaerominimap":
                nested = [entry["file"] for entry in metadata["jars"] if "xaerolib" in entry["file"]]
                if len(nested) != 1:
                    parser.error("Expected exactly one bundled XaeroLib JAR")
                lib = work / "xaerolib.jar"
                lib.write_bytes(archive.read(nested[0]))
                jars.append(lib)
    prism = args.prism_root.resolve()
    minecraft_meta = json.loads((prism / "meta/net.minecraft/26.2.json").read_text(encoding="utf-8"))
    jars.append(prism / "libraries/com/mojang/minecraft/26.2/minecraft-26.2-client.jar")
    for entry in minecraft_meta["libraries"]:
        group, artifact, version, *classifier = entry["name"].split(":")
        filename = f"{artifact}-{version}" + ("-" + classifier[0] if classifier else "") + ".jar"
        path = prism / "libraries" / group.replace(".", "/") / artifact / version / filename
        if path.is_file():
            jars.append(path)
        elif "rules" not in entry:
            parser.error(f"Missing Minecraft runtime dependency: {path}")
    classpath = os.pathsep.join(str(path) for path in [classes, work, *jars])
    run_java_tool("javac", ["-encoding", "UTF-8", "-cp", classpath, "-d", work,
                           root / "src/test/compat/ClientProtocolCheck.java"], work)
    run_java_tool("java", ["-cp", classpath, "ClientProtocolCheck"], work)
    report = {"minecraft": "26.2", "clients": versions,
              "result": "actual native codec decoded all 32 policy payloads", "in_game_tested": False}
    (work / "verification.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
