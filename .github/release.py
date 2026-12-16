"""校验正式版标签，从更新日志提取该版本的发布说明。"""

import re
import subprocess
import sys
from pathlib import Path


def version(source: str) -> tuple[str, int]:
    """读取应用模块中的两个版本字段。"""
    name = re.search(r'^\s*versionName = "([^"]+)"$', source, re.M)
    code = re.search(r"^\s*versionCode = (\d+)$", source, re.M)
    if not name or not code:
        raise SystemExit("缺少应用版本信息")
    return name[1], int(code[1])


def release_notes(tag: str) -> str:
    """确保标签对应当前版本，且内部版本号高于已有正式版本。"""
    config = "app/build.gradle.kts"
    name, code = version(Path(config).read_text(encoding="utf-8"))
    pattern = r"v\d+\.\d+\.\d+"
    if not re.fullmatch(pattern, tag) or tag != f"v{name}":
        raise SystemExit("正式标签须为 v主版本.次版本.修订号，且与应用版本一致")
    tags = subprocess.check_output(["git", "tag", "--list", "v*"], text=True)
    for previous in tags.splitlines():
        if previous == tag or not re.fullmatch(pattern, previous):
            continue
        old = subprocess.check_output(["git", "show", f"{previous}:{config}"], text=True)
        if code <= version(old)[1]:
            raise SystemExit(f"内部版本号必须大于 {previous}")
    log = Path("CHANGELOG.md").read_text(encoding="utf-8")
    section = re.search(rf"^## {re.escape(tag)}\n(.*?)(?=^## |\Z)", log, re.M | re.S)
    if not section or not section[1].strip():
        raise SystemExit(f"缺少 {tag} 更新说明")
    return section[1].strip()


if __name__ == "__main__":
    print(release_notes(sys.argv[1]))
