"""
Prepares a Relayon release for GitHub after `./gradlew assembleRelease`.

    python scripts/make_release.py

Reads the version from app/build.gradle.kts and the notes from release-notes/<version>.json,
then writes dist/Relayon-<version>.apk and dist/update.json (version, SHA-256, size, notes).
Phones read update.json from the latest GitHub release to offer the update in the app.
Publishing is a separate, deliberate step (the command is printed at the end).
"""
import hashlib
import json
import pathlib
import re
import shutil
import sys

REPO = "tsegayegiz/relayon"
root = pathlib.Path(__file__).resolve().parent.parent

gradle = (root / "app" / "build.gradle.kts").read_text(encoding="utf-8")
version_code = int(re.search(r"versionCode\s*=\s*(\d+)", gradle).group(1))
version_name = re.search(r'versionName\s*=\s*"([^"]+)"', gradle).group(1)

notes_file = root / "release-notes" / f"{version_name}.json"
if not notes_file.exists():
    sys.exit(f"Missing {notes_file} (write what's new first)")
notes = json.loads(notes_file.read_text(encoding="utf-8"))

apk = root / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
if not apk.exists():
    sys.exit("Build first: ./gradlew assembleRelease")

dist = root / "dist"
dist.mkdir(exist_ok=True)
for old in dist.iterdir():
    old.unlink()
name = f"Relayon-{version_name}.apk"
target = dist / name
shutil.copyfile(apk, target)

# Same file under a fixed name, so .../releases/latest/download/Relayon.apk always gets the newest app.
shutil.copyfile(apk, dist / "Relayon.apk")

data = target.read_bytes()
manifest = {
    "versionCode": version_code,
    "versionName": version_name,
    "apk": f"https://github.com/{REPO}/releases/download/v{version_name}/{name}",
    "sha256": hashlib.sha256(data).hexdigest(),
    "size": len(data),
    "required": bool(notes.get("required", False)),
    "minSupported": int(notes.get("minSupported", 0)),
    "notes": notes.get("notes", []),
    "notesAm": notes.get("notesAm", []),
}
(dist / "update.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

body = "\n".join("- " + n for n in manifest["notes"])
(dist / "release-body.md").write_text(body + "\n", encoding="utf-8")

print(f"Prepared Relayon {version_name} (code {version_code}), {len(data) / 1048576:.1f} MB")
print(f"SHA-256 {manifest['sha256']}")
print("Publish with:")
print(f'  gh release create v{version_name} dist/{name} dist/update.json --repo {REPO} '
      f'--title "Relayon {version_name}" --notes-file dist/release-body.md')
