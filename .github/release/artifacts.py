"""根据锁定的模块配置展开游戏版本，并验证启动测试与发布使用相同的包。"""

import hashlib
import json
import re
import tomllib
import zipfile
from urllib.request import Request, urlopen

from common import AGENT, BUNDLES, contents, digest, output, read_plan, require, summary

GAME = r"[0-9]+\.[0-9]+(?:\.[0-9]+)?"
MODULE = rf"({GAME})-(fabric|forge|neoforge)"
MAIN_CLASS = "com/qiushui1012/mod/multiyggdrasil/MultiYggdrasil.class"


def game_catalog():
    request = Request("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", headers={"User-Agent": AGENT})
    with urlopen(request, timeout=60) as response:
        return [v["id"] for v in json.load(response)["versions"]
                if v["type"] == "release" and re.fullmatch(GAME, v["id"])]


def game_number(game):
    parts = tuple(map(int, game.split(".")))
    return parts + (0,) * (3 - len(parts))


def game_versions(rule, catalog):
    # Forge 的 >=1.21.5- 包含预览版下界，发布平台只列出正式游戏版本。
    interval = re.fullmatch(rf">=({GAME})-?\s+<({GAME})", rule)
    if interval:
        low, high = map(game_number, interval.groups())
        games = [v for v in catalog if low <= game_number(v) < high]
    elif re.fullmatch(r"[0-9]+\.[0-9]+\.x", rule):
        games = [v for v in catalog if v == rule[:-2] or v.startswith(rule[:-1])]
    else:
        games = [v for v in catalog if v == rule]
    require(games, f"无法展开 Minecraft 版本：{rule}")
    return sorted(games, key=game_number)


def modules(sha, catalog, read=None):
    read = read or contents
    names = json.loads(read("settings.json", sha))["versions"]
    require(isinstance(names, list) and names and len(names) == len(set(names)), f"{sha} 缺少模块或模块重复")
    result = {}
    for name in names:
        match = re.fullmatch(MODULE, name)
        require(match, f"非法模块：{name!r}")
        game, loader = match.groups()
        raw = read(f"versions/{name}/gradle.properties", sha).decode()
        props = dict(row.split("=", 1) for row in raw.splitlines() if row.startswith(("action.", "dependencies.")))
        games = game_versions(props["dependencies.minecraft_dependency"], catalog)
        java = props["action.java_version"]
        loader_version = props["action.loader_version"]
        loader_number = loader_version.removesuffix("-beta") if loader == "neoforge" else loader_version
        extra = props.get("action.extra_mods", "")
        require(game in games and props["action.minecraft_version"] == props["dependencies.minecraft_version"] == game
                and loader == props["action.mod_loader"] and re.fullmatch(r"[0-9]+(?:\.[0-9]+)*", java)
                and re.fullmatch(r"[0-9]+(?:\.[0-9]+)+", loader_number)
                and re.fullmatch(r"(?:[a-z0-9_-]+:[0-9]+(?:\.[0-9]+)+)?", extra), f"模块配置不一致：{name}")
        result[name] = dict(game=game, games=games, loader=loader, loader_version=loader_version, java=java, extra=extra)
    return result


def filenames(module, version):
    stem = f"multiyggdrasil-{module}-{version}"
    return stem + ".jar", stem + "-sources.jar"


SOURCE_METADATA = "META-INF/multiyggdrasil-build.json"


def source_metadata(module, version, commit, config):
    return dict(module=module, version=version, commit=commit, game=config["game"],
                loader=config["loader"], loader_version=config["loader_version"])


def add_source_metadata(folder, version, target):
    require((folder / "source.sha").read_text().strip() == target["sha"], "源码包与发布提交不一致")
    for module, config in target["modules"].items():
        require(re.fullmatch(MODULE, module), f"非法模块名称：{module}")
        path = folder / filenames(module, version)[1]
        metadata = source_metadata(module, version, target["sha"], config)
        # 多个游戏版本可以共用源码，随包保留适用版本和构建提交，方便下载者定位对应代码。
        with path.open("r+b") as stream, zipfile.ZipFile(stream, "a") as archive:
            require(SOURCE_METADATA not in archive.namelist(), f"源码包已包含构建记录：{path}")
            archive.writestr(zipfile.ZipInfo(SOURCE_METADATA), json.dumps(metadata, sort_keys=True) + "\n")


def check_jar(path, config, tag):
    with zipfile.ZipFile(path) as jar:
        if config["loader"] == "fabric":
            descriptor = json.loads(jar.read("fabric.mod.json"))
            valid = descriptor["id"] == "multiyggdrasil" and descriptor["version"] == tag
        else:
            neo = config["loader"] == "neoforge" and game_number(config["game"]) >= (1, 20, 5)
            descriptor = "META-INF/neoforge.mods.toml" if neo else "META-INF/mods.toml"
            mods = tomllib.loads(jar.read(descriptor).decode())["mods"]
            valid = any(m["modId"] == "multiyggdrasil" and m["version"] == tag for m in mods)
        require(valid and "com/qiushui1012/lib/qualia/ini/Ini.class" in jar.namelist(),
                f"模组 ID、版本或内嵌 QualiaIni 不符合要求：{path}")
        header = jar.read(MAIN_CLASS)[:8]
        require(header.startswith(b"\xca\xfe\xba\xbe") and len(header) == 8, f"无效的入口类：{path}")
        # 部分旧版模块声明的启动 JDK 低于实际字节码要求。
        minimum = int.from_bytes(header[6:], "big") - 44
        java = config["java"]
        return str(minimum) if minimum > int(java.split(".")[0]) else java


def inspect(plan):
    tests, files = [], {}
    for line, target in plan["targets"].items():
        folder = BUNDLES / f"release-{line}"
        require((folder / "source.sha").read_text().strip() == target["sha"], f"{line} 构建提交不一致")
        for module, config in target["modules"].items():
            require(re.fullmatch(MODULE, module), "非法模块名称")
            jar, sources = filenames(module, plan["tag"])
            require(jar not in files, f"构件名称冲突：{jar}")
            java = check_jar(folder / jar, config, plan["tag"])
            with zipfile.ZipFile(folder / sources) as archive:
                require(any(n.endswith(".java") for n in archive.namelist()), f"源码包为空：{sources}")
                require(archive.namelist().count(SOURCE_METADATA) == 1 and
                        json.loads(archive.read(SOURCE_METADATA)) == source_metadata(module, plan["tag"], target["sha"], config),
                        f"源码包构建记录与发布计划不一致：{sources}")
            files[jar], files[sources] = folder / jar, folder / sources
            tests.append(dict(config, line=line, module=module, jar=jar, java=java))
    hashes = {name: digest(path) for name, path in files.items()}
    for test in tests:
        test["checksum"] = hashes[test["jar"]]
    locked = json.dumps([plan, hashes], sort_keys=True, separators=(",", ":")).encode()
    return tests, files, hashes, hashlib.sha256(locked).hexdigest()


def notes(plan, hashes):
    rows = [plan["notes"], "", "| 模块 | 支持的 Minecraft 版本 | 源码 | 主包 SHA-256 |", "|---|---|---|---|"]
    for target in plan["targets"].values():
        sha = target["sha"]
        for name, config in target["modules"].items():
            jar, _ = filenames(name, plan["tag"])
            rows.append(f"| {name} | {', '.join(config['games'])} | [{sha[:8]}](https://github.com/{plan['repo']}/commit/{sha}) | `{hashes[jar]}` |")
    return "\n".join(rows).strip()


if __name__ == "__main__":
    plan = read_plan()
    tests, _, hashes, checksum = inspect(plan)
    output("tests", json.dumps(tests))
    output("checksum", checksum)
    summary(f"已校验 {len(tests)} 个主包与源码包。\n\n" + notes(plan, hashes))
