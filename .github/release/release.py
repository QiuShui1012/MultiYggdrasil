"""手动发布以首次锁定的各分支提交和启动测试通过的文件为准。"""

import json
import os
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import quote, urlencode

from artifacts import add_source_metadata, game_catalog, inspect, modules, notes
from common import (ANCHOR, BRANCHES, VERSION_LINE, artifact, check_plan, contents, github, mod_version,
                    output, pages, read_plan, release_type, require, require_published, summary, tag_record)


def gh(*args):
    subprocess.run(["gh", *args, "--repo", os.environ["GITHUB_REPOSITORY"]], check=True)


def generate_notes(tag, sha):
    releases = sorted((r for r in pages("releases") if not r["draft"] and r.get("published_at")),
                      key=lambda r: r["published_at"], reverse=True)
    payload = {"tag_name": tag, "target_commitish": sha}
    for item in releases:
        previous = item["tag_name"]
        if previous == tag or (item["prerelease"] and release_type(tag) == "release"):
            continue
        compare = github(f"compare/{quote(previous, safe='')}...{sha}?per_page=1", missing=True)
        if compare and compare["status"] in {"ahead", "identical"}:
            payload["previous_tag_name"] = previous
            break
    if releases and "previous_tag_name" not in payload:
        summary("没有找到 6.x 分支的历史发布标签，跳过跨分支的增量说明。")
        return ""
    return github("releases/generate-notes", payload)["body"]


def prepare():
    require(os.environ["GITHUB_REF"] == "refs/heads/" + BRANCHES[ANCHOR], "请在 dev/authlib-6.x 分支发起发布")
    tag, run = os.environ["RELEASE_TAG"], os.environ["GITHUB_RUN_ID"]
    kind = release_type(tag)
    saved = artifact("release-plan")
    path = Path("plan.json")
    if saved:
        gh("run", "download", run, "-n", "release-plan")
        plan = check_plan(json.loads(path.read_bytes()))
    else:
        refs = {r["ref"]: r["object"]["sha"] for r in github("git/matching-refs/heads/dev/authlib-")}
        missing = [branch for branch in BRANCHES.values() if "refs/heads/" + branch not in refs]
        require(not missing, "远程仓库缺少发布分支：" + ", ".join(missing))
        targets = {line: {"sha": refs["refs/heads/" + branch]} for line, branch in BRANCHES.items()}
        plan = check_plan(dict(repo=os.environ["GITHUB_REPOSITORY"], run=run, tag=tag, targets=targets, notes=""))
        catalog = game_catalog()
        for line, target in targets.items():
            print("读取模块配置：", BRANCHES[line], target["sha"], flush=True)
            target["modules"] = modules(target["sha"], catalog)
        plan["notes"] = os.environ.get("RELEASE_NOTES", "").rstrip("\r\n")
        if not plan["notes"].strip() and os.environ["GENERATE_RELEASE_NOTES"] == "true":
            plan["notes"] = generate_notes(tag, targets[ANCHOR]["sha"])
        path.write_text(json.dumps(plan, indent=2) + "\n", encoding="utf-8")
    if os.environ["DRY_RUN"] == "false":
        previous = tag_record(plan)
        require(previous or not find_release(tag), f"发布 {tag} 已存在，缺少对应的发布记录")
    builds = [dict(line=line, sha=t["sha"]) for line, t in plan["targets"].items()]
    output("builds", json.dumps(builds))
    output("new", str(not saved).lower())
    output("stable", str(kind == "release").lower())
    summary(f"**MultiYggdrasil {tag}**\n\n" + "\n".join(
        f"- {BRANCHES[line]} @ {t['sha']}，{len(t['modules'])} 个模块" for line, t in plan["targets"].items()))


def find_release(tag):
    # 按标签查询可能遗漏草稿。
    return github("releases/tags/" + tag, missing=True) or next((r for r in pages("releases") if r["tag_name"] == tag), None)


def upload_assets(release, files, expected):
    path = f"releases/{release['id']}/assets"
    assets = {item["name"]: item for item in pages(path)}
    require(assets.keys() <= expected.keys(), "现有发布中包含未知文件")
    for name, checksum in expected.items():
        old = assets.get(name)
        if old and old["state"] == "uploaded":
            require(old.get("digest") == checksum, f"远程文件内容冲突：{name}")
            continue
        require(release["draft"] and (not old or old["state"] == "starter"), f"无法补传：{name}")
        if old:
            github(f"releases/assets/{old['id']}", method="DELETE")
        gh("release", "upload", release["tag_name"], str(files[name]))
    uploaded = list(pages(path))
    require(len(uploaded) == len(expected) and {a["name"]: a.get("digest") for a in uploaded
                                                if a["state"] == "uploaded"} == expected,
            "GitHub 发布文件缺失或校验失败")


def publish():
    plan = read_plan()
    tests, files, hashes, checksum = inspect(plan)
    require(checksum == os.environ["TESTED_SHA256"], "文件或配置与启动测试不一致")
    tag, sha = plan["tag"], plan["targets"][ANCHOR]["sha"]
    prerelease = release_type(tag) != "release"
    record = dict(repo=plan["repo"], run=plan["run"], tag=tag, checksum=checksum,
                  targets={line: t["sha"] for line, t in plan["targets"].items()})
    existing = tag_record(plan)
    release = find_release(tag)
    if existing:
        require(existing == record, "已锁定的发布文件或配置发生变化")
    else:
        require(not release, f"已有未受本次发布管理的草稿：{tag}")
        obj = github("git/tags", {"tag": tag, "message": json.dumps(record, sort_keys=True),
                                  "object": sha, "type": "commit"})
        github("git/refs", {"ref": "refs/tags/" + tag, "sha": obj["sha"]})
    if not release:
        release = github("releases", {"tag_name": tag, "name": f"MultiYggdrasil {tag}", "target_commitish": sha,
                                      "body": notes(plan, hashes), "draft": True, "prerelease": prerelease})
    require(release["prerelease"] == prerelease, f"{tag} 发布类型冲突")
    upload_assets(release, files, {t["jar"]: "sha256:" + hashes[t["jar"]] for t in tests})
    if release["draft"]:
        release = github(f"releases/{release['id']}", {"draft": False, "prerelease": prerelease,
                                                      "make_latest": "false" if prerelease else "true"}, method="PATCH")
    summary(f"已发布 [{tag}]({release['html_url']})，共 {len(tests)} 个主包。")


def bump():
    plan, line = read_plan(), os.environ["LINE"]
    tag, base = plan["tag"], BRANCHES[line]
    require(release_type(tag) == "release" and tag_record(plan), "只有公开的正式版允许升版")
    require_published(tag)
    major, minor, patch = map(int, tag.split("."))
    next_version = f"{major}.{minor}.{patch + 1}"
    locked = plan["targets"][line]["sha"]
    sha = github("git/ref/heads/" + base)["object"]["sha"]
    if sha != locked:
        require(github(f"compare/{locked}...{sha}?per_page=1")["status"] == "ahead", f"{base} 历史已变化")
    locked_props = contents("gradle.properties", locked)
    current = mod_version(locked_props if sha == locked else contents("gradle.properties", sha))
    if current == next_version:
        summary(f"{base} 已升级到 {current}。")
        return
    require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:\+[^\s]+)?", current)
            and tuple(map(int, current.split("+")[0].split("."))) <= (major, minor, patch)
            and current == mod_version(locked_props), f"{base} 当前版本 {current} 与发布不符")
    head = f"release-bump/{tag}/authlib-{line}"
    title = f"chore(release): bump mod version to {next_version} [skip ci]"
    query = urlencode(dict(state="all", base=base, head=plan["repo"].split("/")[0] + ":" + head))
    prior = github("pulls?" + query)
    ref = github("git/ref/heads/" + head, missing=True)
    require(not prior or (ref and len(prior) == 1 and prior[0]["state"] == "open" and prior[0]["title"] == title
                          and prior[0]["head"]["sha"] == ref["object"]["sha"]), f"{head} 的升版 PR 已关闭或被修改")
    # PR 始终从发布提交分出，开发分支后续的其他改动不进入升版提交。
    updated = VERSION_LINE.sub(lambda m: m[1] + next_version.encode() + m[3], locked_props)
    if ref:
        commit = github("commits/" + ref["object"]["sha"])
        require(commit["commit"]["message"] == title and [p["sha"] for p in commit["parents"]] == [locked]
                and [f["filename"] for f in commit["files"]] == ["gradle.properties"]
                and contents("gradle.properties", ref["object"]["sha"]) == updated, f"{head} 存在非预期更改")
    else:
        tree = github("git/trees", {"base_tree": github("git/commits/" + locked)["tree"]["sha"], "tree": [
            {"path": "gradle.properties", "mode": "100644", "type": "blob", "content": updated.decode()}]})
        commit = github("git/commits", {"message": title, "tree": tree["sha"], "parents": [locked]})
        github("git/refs", {"ref": "refs/heads/" + head, "sha": commit["sha"]})
    pr = prior[0] if prior else github("pulls", {"title": title, "base": base, "head": head,
                                               "body": f"发布 {tag} 后将开发版本更新至 {next_version}。"})
    summary(f"{base}：[升版 PR]({pr['html_url']})")


if __name__ == "__main__":
    command = sys.argv[1]
    if command == "cache":
        output("built", str(artifact("release-" + os.environ["LINE"])).lower())
    elif command == "sources":
        plan = read_plan()
        add_source_metadata(Path("source/build/libs"), plan["tag"], plan["targets"][os.environ["LINE"]])
    elif command == "prepare":
        prepare()
    else:
        require(os.environ["DRY_RUN"] == "false", "预演禁止写入仓库")
        {"publish": publish, "bump": bump}[command]()
