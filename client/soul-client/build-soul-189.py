"""Builds the Soul Client 1.8.9 pack (Ornithe) and lists it in client/versions.json.

  1. gradle --project-dir client/soul-mods/soul-client-189 build
  2. python client/soul-client/build-soul-189.py

The public mods are pinned to exact Modrinth files and downloaded from there on
install; only our own mod rides along in overrides/.
"""
import datetime, json, pathlib, urllib.request, zipfile

VERSION, LOADER = "1.0.0", "0.19.5"
CLIENT = pathlib.Path(__file__).resolve().parent.parent
MODS = {  # sha1 of the tested file -> file it is
    "3223e4ce2dcec4593198f0f6b461dc4532ec80e8": "argentum-1.3.2",
    "1deb7a58fa3800d21155c0092992f86a29b7fbfa": "argentum-extras-1.3.2",
    "88b86526ea1c25a04619fb09f332311d75dff936": "Sarcio-1.2.1",
    "8508d859a80659229e2ceda79ace27b313785e1c": "lomka-1.0.0-ornithe+1.8.9",
    "6de6271329e0c83e3ccc0512a0d3cfcc3e790d3f": "Ksyxis-1.4.6",
    "0b6c531a101dd3429a706dd1165d9be4977ee51e": "pylon-0.3.3",
    "48e4285a9fa654bf7f56c5884baa6bae5d66fa03": "ornithe-standard-libraries-0.28.0",
}
# argentum: the OpenGL FPS engine. The other keys keep their defaults.
ARGENTUM = {"biome_blend_radius": 1}
ARGENTUM_EXTRAS = {"achievement_toasts": False}
OPTIONS = """renderDistance:8
fancyGraphics:false
ao:1
particles:1
renderClouds:false
maxFps:260
enableVsync:false
entityShadows:false
useVbo:true
mipmapLevels:2
guiScale:0
gamma:0.5
snooperEnabled:false
showInventoryAchievementHint:false
"""


def modrinth(hashes):
    req = urllib.request.Request(
        "https://api.modrinth.com/v2/version_files",
        json.dumps({"hashes": hashes, "algorithm": "sha1"}).encode(),
        {"User-Agent": "soul-client-build", "Content-Type": "application/json"},
    )
    return json.load(urllib.request.urlopen(req, timeout=60))


def main():
    jar = CLIENT / f"soul-mods/soul-client-189/build/libs/soul-client-189-{VERSION}+mc1.8.9.jar"
    if not jar.is_file():
        raise SystemExit(f"Missing {jar}, build the mod first")
    found = modrinth(list(MODS))
    files = []
    for sha1 in MODS:
        f = next(f for f in found[sha1]["files"] if f["hashes"]["sha1"] == sha1)
        files.append({
            "path": "mods/" + f["filename"], "hashes": f["hashes"], "fileSize": f["size"],
            "env": {"client": "required", "server": "unsupported"}, "downloads": [f["url"]],
        })
    index = {
        "formatVersion": 1, "game": "minecraft", "versionId": VERSION, "name": "Soul Client 1.8.9",
        "summary": "1.8.9 PvP client: FPS engine, clean HUD, Hypixel tools.",
        # .mrpack has no key for Ornithe; Soul Launcher reads this one.
        "soulLoader": "ornithe",
        "files": files, "dependencies": {"minecraft": "1.8.9", "fabric-loader": LOADER},
    }
    out = CLIENT / "version-1.8.9/soul-client-1-8-9.mrpack"
    out.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("modrinth.index.json", json.dumps(index, indent=1))
        z.writestr("overrides/options.txt", OPTIONS)
        z.writestr("overrides/config/argentum.json", json.dumps(ARGENTUM, indent=1))
        z.writestr("overrides/config/argentum-extras.json", json.dumps(ARGENTUM_EXTRAS, indent=1))
        z.write(jar, "overrides/mods/" + jar.name)

    path = CLIENT / "versions.json"
    versions = [v for v in json.loads(path.read_text("utf-8-sig"))["versions"] if v["id"] != "1.8.9"]
    versions.insert(0, {
        "id": "1.8.9", "name": "Soul Client 1.8.9", "mcVersion": "1.8.9", "loader": "ornithe", "loaderVersion": LOADER,
        "featured": True, "zip": "client/version-1.8.9/" + out.name, "modCount": len(files) + 1,
        "released": datetime.date.today().isoformat(),
        "notes": "PvP client with an FPS engine, a clean HUD and Hypixel tools.",
    })
    path.write_text(json.dumps({"versions": versions}, indent=2) + "\n", "utf-8", newline="\n")
    print(f"{out} ({out.stat().st_size // 1024} KB, {len(files)} public mods)")


main()
