"""记录平台回执；请求中断且无法确认远端结果时，禁止重复提交。"""

import json
import os
import re
import subprocess
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from artifacts import filenames, inspect
from common import AGENT, digest, github, pages, read_plan, release_type, require, require_published, summary, tag_record

MODRINTH = "https://api.modrinth.com/v2"
CURSEFORGE = "https://minecraft.curseforge.com/api/projects/1303093/upload-file"
PROJECT = "LstvoJcB"
LOADERS = {"fabric": "Fabric", "neoforge": "NeoForge", "forge": "Forge"}


class Rejected(RuntimeError):
    """平台明确拒收后，修复原因即可重跑。"""


def multipart(url, auth, field, metadata, files):
    # 从标准输入传递凭据，避免令牌出现在进程参数和命令错误中。
    args = ["curl", "--silent", "--show-error", "--max-time", "240", "--user-agent", AGENT,
            "--header", "@-", "--write-out", "\n%{http_code}", "--form-string", f"{field}={json.dumps(metadata)}"]
    for part, path in files.items():
        args.extend(["--form", f"{part}=@{path}"])
    result = subprocess.run([*args, url], input=auth + "\n", capture_output=True, text=True, check=True)
    body, status = result.stdout.rsplit("\n", 1)
    if int(status) in {400, 401, 403, 404, 413, 415, 422, 429}:
        raise Rejected(f"平台拒绝上传：HTTP {status}")
    require(200 <= int(status) < 300, f"上传结果不确定：HTTP {status}")
    return str(json.loads(body)["id"])


def run_url():
    return f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"


def record(sha, context, state, description):
    status = github("statuses/" + sha, dict(context=context, target_url=run_url(), state=state, description=description))
    # 两个平台并行写入，限制频率以免触发 GitHub 的内容创建限制。
    time.sleep(2)
    return status["id"]


def from_actions(status):
    creator = status.get("creator") or {}
    return (status.get("target_url") == run_url() and creator.get("type") == "Bot"
            and creator.get("login") == "github-actions[bot]" and creator.get("id") == 41898282)


def previous(sha, context, curseforge):
    statuses = (s for s in pages(f"commits/{sha}/statuses") if s["context"] == context)
    latest = next(statuses, None)
    if not latest:
        return None
    state, description = latest["state"], latest["description"]
    if from_actions(latest):
        require(state == "success" or (state, description) in {("pending", "上传中"), ("failure", "rejected")},
                f"{context} 的发布状态无效")
        return latest
    # 只允许维护者就紧邻的本次自动上传作出一次人工确认，旧命令不能授权新的重传。
    pending = next(statuses, None)
    creator = latest.get("creator") or {}
    login = creator.get("login", "")
    require(curseforge and latest.get("target_url") == run_url() and creator.get("type") == "User"
            and re.fullmatch(r"[a-zA-Z0-9-]+", login) and pending and from_actions(pending)
            and pending["state"] == "pending" and pending["description"] == "上传中",
            f"{context} 的回执不属于当前运行或来源不可信")
    access = github(f"collaborators/{login}/permission")
    require(access["user"]["id"] == creator["id"] and access["role_name"] in {"admin", "maintain"},
            f"{login} 未获授权确认 CurseForge 上传")
    marker = f"manual:{pending['id']}:"
    require(isinstance(description, str) and description.startswith(marker) and state in {"success", "failure"}
            and (state != "failure" or description == marker + "absent"), f"{context} 的人工确认记录无效")
    return dict(latest, description=description[len(marker):])


def recovery(sha, context, pending_id):
    repo = os.environ["GITHUB_REPOSITORY"]
    command = (f"gh api --method POST 'repos/{repo}/statuses/{sha}' -f 'context={context}' "
               f"-f 'target_url={run_url()}'")
    summary(f"""### CurseForge 待核实：`{context}`

先重跑原任务核对最新回执。如果状态仍为 `pending`（编号 `{pending_id}`），请由拥有 `admin` 或 `maintain` 权限的维护者在 CurseForge 项目 `1303093` 核对本次文件名、内容及源码附件的父文件。仅在结果明确后用个人账号执行以下一条 Bash 命令。

确认已上传，输入对应的 CurseForge 文件 ID：
```bash
read -rp 'File ID: ' id && [[ "$id" =~ ^[1-9][0-9]*$ ]] && {command} -f state=success -f "description=manual:{pending_id}:$id"
```
确认未上传，授权重传该文件：
```bash
{command} -f state=failure -f 'description=manual:{pending_id}:absent'
```
只重跑[原工作流]({run_url()})的失败任务。""")


def send(sha, context, upload, reconcile=None):
    curseforge = reconcile is None
    pattern = r"[1-9][0-9]*" if curseforge else r"[A-Za-z0-9]{8}"
    prior = previous(sha, context, curseforge)
    receipt = reconcile() if reconcile else None
    if prior and prior["state"] == "success":
        saved = prior["description"]
        require(isinstance(saved, str) and re.fullmatch(pattern, saved) and (curseforge or saved == receipt),
                f"{context} 的回执格式错误或与远端文件冲突")
        return saved
    pending_id = None
    if receipt is None:
        if prior and prior["state"] == "pending":
            if curseforge:
                recovery(sha, context, prior["id"])
            raise ValueError(f"{context} 上次上传结果不明，禁止自动重传")
        pending_id = record(sha, context, "pending", "上传中")
    try:
        if receipt is None:
            receipt = upload()
        require(isinstance(receipt, str) and re.fullmatch(pattern, receipt), f"无效的上传回执：{context}")
        record(sha, context, "success", receipt)
    except Rejected:
        record(sha, context, "failure", "rejected")
        raise
    except Exception:
        if curseforge and pending_id:
            recovery(sha, context, pending_id)
        raise
    return receipt


def modrinth(sha, context, token, config, metadata, primary, sources):
    files = {"primary": primary, "sources": sources}
    hashes = {path.name: digest(path, "sha512") for path in files.values()}

    def reconcile():
        request = Request(f"{MODRINTH}/version_file/{hashes[primary.name]}?algorithm=sha512",
                          headers={"Authorization": token, "User-Agent": AGENT})
        try:
            with urlopen(request, timeout=60) as response:
                remote = json.load(response)
        except HTTPError as error:
            if error.code == 404:
                return None
            raise
        require(isinstance(remote["id"], str) and remote["project_id"] == PROJECT
                and remote["version_number"] == metadata["tag"]
                and remote["version_type"] == metadata["kind"] and remote["loaders"] == [config["loader"]]
                and set(remote["game_versions"]) == set(config["games"])
                and {f["filename"]: f["hashes"]["sha512"] for f in remote["files"]} == hashes
                and [f["filename"] for f in remote["files"] if f["primary"]] == [primary.name],
                f"Modrinth 已有不同元数据的文件：{primary.name}")
        return remote["id"]

    data = dict(project_id=PROJECT, version_number=metadata["tag"], name=metadata["name"],
                version_type=metadata["kind"], changelog=metadata["notes"], dependencies=[],
                game_versions=config["games"], loaders=[config["loader"]], featured=True,
                primary_file="primary", file_parts=list(files), file_types={"sources": "sources-jar"})
    return send(sha, context, lambda: multipart(MODRINTH + "/version", "Authorization: " + token,
                                                "data", data, files), reconcile)


def curseforge(sha, context, token, config, metadata, primary, sources):
    base = dict(changelog=metadata["notes"], changelogType="markdown", releaseType=metadata["kind"])
    main = dict(base, displayName=metadata["name"],
                gameVersionNames=[*config["games"], LOADERS[config["loader"]], "Server"])

    def upload(path, data):
        return multipart(CURSEFORGE, "X-Api-Token: " + token, "metadata", data, {"file": path})

    parent = send(sha, context + "/jar", lambda: upload(primary, main))
    child = send(sha, context + "/sources", lambda: upload(sources, dict(base, parentFileID=int(parent))))
    return f"{parent}, {child}"


def run():
    require(os.environ["DRY_RUN"] == "false", "预演禁止向平台上传文件")
    platform = os.environ["PLATFORM"]
    publish = {"modrinth": modrinth, "curseforge": curseforge}[platform]
    token = os.environ[platform.upper() + "_TOKEN"]
    require(token and not any(char in token for char in "\r\n"), f"{platform} 未配置有效令牌")
    plan = read_plan()
    _, files, _, checksum = inspect(plan)
    record = tag_record(plan)
    require(record and record["checksum"] == checksum, "分发文件与 GitHub 标签记录不一致")
    tag = plan["tag"]
    require_published(tag)
    url = f"https://github.com/{plan['repo']}/releases/tag/{tag}"
    for line, target in plan["targets"].items():
        for module, config in target["modules"].items():
            print(f"{platform} / {line} / {module}", flush=True)
            jar, sources = filenames(module, tag)
            metadata = dict(tag=tag, kind=release_type(tag), name=f"MultiYggdrasil {module} v{tag}",
                            notes=(plan["notes"] + "\n\n" + url).strip())
            context = f"release/{tag}/{module}/{platform}"
            try:
                receipt = publish(target["sha"], context, token, config, metadata, files[jar], files[sources])
            except Exception as error:
                summary(f"{context} 未完成：{error}。已确认的文件将在重跑时跳过。")
                raise
            summary(f"- {context}：{receipt}")


if __name__ == "__main__":
    run()
