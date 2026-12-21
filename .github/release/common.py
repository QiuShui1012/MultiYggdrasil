"""发布任务共用的版本约束与 GitHub 接口。"""

import base64
import hashlib
import json
import os
import re
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen

ANCHOR = "6.x"
BRANCHES = {line: "dev/authlib-" + line for line in ("1.x", "2.x-4.x", "5.x", ANCHOR, "7.x-9.x", "10.x")}
NUMBER = r"(?:0|[1-9][0-9]*)"
VERSION = rf"{NUMBER}\.{NUMBER}\.{NUMBER}(?:\+(?:alpha|beta|pre-release|rc|build|hotfix)\.{NUMBER})?"
VERSION_LINE = re.compile(rb"(?m)^(mod\.version[ \t]*=[ \t]*)([^\s#]+)([ \t]*)(?=\r?$)")
BUNDLES = Path("artifacts")
AGENT = "QiuShui1012/MultiYggdrasil (github.com/QiuShui1012/MultiYggdrasil)"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def release_type(tag):
    require(len(tag) <= 64 and re.fullmatch(VERSION, tag), "发布版本格式错误")
    return "beta" if "+" in tag else "release"


def mod_version(props):
    matches = VERSION_LINE.findall(props)
    require(len(matches) == 1, "必须有且仅有一行有效的 mod.version")
    return matches[0][1].decode()


def digest(path, algorithm="sha256"):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, algorithm).hexdigest()


def output(key, value):
    require("\n" not in value and "\r" not in value, f"输出 {key} 中有换行符")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as stream:
        print(f"{key}={value}", file=stream)


def summary(text):
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as stream:
        print(text, file=stream)


def github(path, data=None, *, method=None, missing=False):
    url = f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/{path}"
    request = Request(url, method=method, data=None if data is None else json.dumps(data).encode(), headers={
        "Authorization": "Bearer " + os.environ["GH_TOKEN"], "User-Agent": AGENT,
        "Content-Type": "application/json", "Accept": "application/vnd.github+json",
    })
    try:
        with urlopen(request, timeout=60) as response:
            return None if response.status == 204 else json.load(response)
    except HTTPError as error:
        if missing and error.code == 404:
            return None
        if path == "pulls" and data is not None and error.code == 403:
            raise RuntimeError("创建升版 PR 失败（HTTP 403）。请在 Settings → Actions → General → Workflow permissions "
                               "开启 Allow GitHub Actions to create and approve pull requests 后重跑升版任务。") from error
        raise RuntimeError(f"GitHub {request.get_method()} {path}: HTTP {error.code}") from error


def pages(path):
    page = 1
    while True:
        batch = github(f"{path}?per_page=100&page={page}")
        yield from batch
        if len(batch) < 100:
            return
        page += 1


def contents(path, sha):
    return base64.b64decode(github(f"contents/{path}?ref={sha}")["content"])


def artifact(name):
    run = os.environ["GITHUB_RUN_ID"]
    matches = github(f"actions/runs/{run}/artifacts?name={quote(name)}")["artifacts"]
    require(not matches or (len(matches) == 1 and matches[0]["name"] == name and not matches[0]["expired"]),
            f"构件已过期或重复：{name}")
    return bool(matches)


def check_plan(plan):
    tag = plan["tag"]
    release_type(tag)
    require(os.environ["GITHUB_REF"] == "refs/heads/" + BRANCHES[ANCHOR]
            and plan["repo"] == os.environ["GITHUB_REPOSITORY"] and plan["run"] == os.environ["GITHUB_RUN_ID"]
            and tag == os.environ["RELEASE_TAG"] and set(plan["targets"]) == set(BRANCHES)
            and plan["targets"][ANCHOR]["sha"] == os.environ["GITHUB_SHA"]
            and all(re.fullmatch("[0-9a-f]{40}", t["sha"]) for t in plan["targets"].values()),
            "发布计划与分支、版本或运行记录不一致")
    return plan


def read_plan():
    return check_plan(json.loads((BUNDLES / "release-plan/plan.json").read_bytes()))


def require_published(tag):
    release = github("releases/tags/" + tag, missing=True)
    require(release and release["tag_name"] == tag and release["draft"] is False and release.get("published_at")
            and release["prerelease"] == (release_type(tag) != "release"), f"{tag} 尚未公开或发布类型不符")


def tag_record(plan):
    tag = plan["tag"]
    ref = github("git/ref/tags/" + tag, missing=True)
    if not ref:
        return None
    require(ref["object"]["type"] == "tag", f"{tag} 已被轻量标签占用")
    obj = github("git/tags/" + ref["object"]["sha"])
    record = json.loads(obj["message"])
    require(obj["object"]["sha"] == plan["targets"][ANCHOR]["sha"] and record["tag"] == tag
            and record["repo"] == plan["repo"] and record["run"] == plan["run"]
            and record["targets"] == {line: t["sha"] for line, t in plan["targets"].items()},
            f"{tag} 已绑定其他源码或运行记录，请重跑原工作流：{record['run']}")
    return record
