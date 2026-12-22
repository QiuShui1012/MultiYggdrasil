"""离线验证发布计划、构件校验、失败恢复和升版保护。"""

import json
import os
import tempfile
import unittest
import zipfile
from contextlib import chdir
from pathlib import Path
from unittest.mock import Mock, patch

import artifacts
import common
import mod_sites
import release

TAG = "1.2.0"
SHA = "a" * 40
ENV = {"GITHUB_REPOSITORY": "example/MultiYggdrasil", "GITHUB_RUN_ID": "42", "RELEASE_TAG": TAG,
       "GITHUB_REF": "refs/heads/dev/authlib-6.x", "GITHUB_SHA": SHA, "DRY_RUN": "true", "LINE": "6.x",
       "GENERATE_RELEASE_NOTES": "true", "GITHUB_STEP_SUMMARY": os.devnull, "GITHUB_OUTPUT": os.devnull}


def status(context="example", state="pending", description="上传中", **overrides):
    return {"id": 101, "context": context, "state": state, "description": description,
            "target_url": mod_sites.run_url(), "creator": {"login": "github-actions[bot]", "type": "Bot", "id": 41898282},
            **overrides}


@patch.dict(os.environ, ENV)
class ReleaseTests(unittest.TestCase):
    def setUp(self):
        temp = self.enterContext(tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent))
        self.enterContext(chdir(temp))
        self.plan = dict(tag=TAG, repo=ENV["GITHUB_REPOSITORY"], run="42", notes="更新内容",
                         targets={line: {"sha": SHA, "modules": {}} for line in common.BRANCHES})

    def test_invalid_input_never_reaches_github(self):
        with patch.object(release, "artifact") as lookup:
            for tag in ("", "1.2", "v1.2.3", "1.2.3+rc.01", "1.2.3\n", "$(example)", "1.2.3;example"):
                with self.subTest(tag=tag), patch.dict(os.environ, RELEASE_TAG=tag), self.assertRaises(ValueError):
                    release.prepare()
            with patch.dict(os.environ, GITHUB_REF="refs/heads/dev/authlib-10.x"), self.assertRaises(ValueError):
                release.prepare()
            lookup.assert_not_called()

    def test_prepare_reports_all_missing_branches_before_build(self):
        refs = [{"ref": "refs/heads/dev/authlib-7.x", "object": {"sha": SHA}}]
        with (patch.object(release, "artifact", return_value=False), patch.object(release, "github", return_value=refs),
              patch.object(release, "game_catalog") as catalog, self.assertRaises(ValueError) as raised):
            release.prepare()
        for branch in common.BRANCHES.values():
            self.assertIn(branch, str(raised.exception))
        catalog.assert_not_called()

    def test_missing_authlib_10_stops_before_build_and_cannot_resume_a_partial_plan(self):
        refs = [{"ref": "refs/heads/" + branch, "object": {"sha": SHA}}
                for line, branch in common.BRANCHES.items() if line != "10.x"]
        with (patch.object(release, "artifact", return_value=False), patch.object(release, "github", return_value=refs),
              patch.object(release, "game_catalog") as catalog, patch.object(release, "modules", return_value={}),
              patch.object(release, "generate_notes", return_value=""), self.assertRaisesRegex(ValueError, r"dev/authlib-10\.x")):
            release.prepare()
        catalog.assert_not_called()
        self.plan["targets"].pop("10.x")
        with self.assertRaises(ValueError):
            common.check_plan(self.plan)

    def test_pr_permission_error_identifies_repository_setting(self):
        denied = common.HTTPError("https://api.github.com", 403, "Forbidden", {}, None)
        with (patch.dict(os.environ, GH_TOKEN="example"), patch.object(common, "urlopen", side_effect=denied),
              self.assertRaisesRegex(RuntimeError, "Allow GitHub Actions to create and approve pull requests")):
            common.github("pulls", {"title": "example"})

    def test_prepare_reuses_the_original_commits_and_notes(self):
        self.plan["targets"]["10.x"] = {"sha": "b" * 40, "modules": {}}
        refs = [{"ref": "refs/heads/dev/authlib-" + line, "object": {"sha": target["sha"]}}
                for line, target in self.plan["targets"].items()]
        refs.append({"ref": "refs/heads/dev/authlib-7.x", "object": {"sha": "c" * 40}})
        with (patch.object(release, "artifact", side_effect=[False, True]), patch.object(release, "gh"),
              patch.object(release, "github", return_value=refs) as api, patch.object(release, "game_catalog"),
              patch.object(release, "modules", return_value={}), patch.object(release, "output") as output,
              patch.object(release, "tag_record") as tag, patch.object(release, "find_release") as published,
              patch.object(release, "generate_notes", return_value="更新内容") as notes):
            release.prepare()
            release.prepare()
            tag.assert_not_called()
            published.assert_not_called()
            self.assertEqual(json.loads(Path("plan.json").read_bytes()), self.plan)
            result = dict(c.args for c in output.call_args_list)
            builds = json.loads(result["builds"])
            self.assertCountEqual([item["line"] for item in builds], ["1.x", "2.x-4.x", "5.x", "6.x", "7.x-9.x", "10.x"])
            self.assertIn({"line": "10.x", "sha": "b" * 40}, builds)
            self.assertEqual(result["stable"], "true")
            api.assert_called_once()
            notes.assert_called_once_with(TAG, SHA)

    def test_custom_markdown_is_locked_and_shared_by_all_platforms(self):
        markdown = "# What's new\n\n- `example`\n\n# 新更改\n\n**更新** [说明](https://example.org)"
        refs = [{"ref": "refs/heads/" + branch, "object": {"sha": SHA}} for branch in common.BRANCHES.values()]
        with (patch.dict(os.environ, RELEASE_NOTES=markdown + "\n", GENERATE_RELEASE_NOTES="true"),
              patch.object(release, "artifact", side_effect=[False, True]), patch.object(release, "gh"),
              patch.object(release, "github", return_value=refs), patch.object(release, "game_catalog"),
              patch.object(release, "modules", return_value={}), patch.object(release, "generate_notes") as generate):
            release.prepare()
            os.environ["RELEASE_NOTES"] = "其他说明"
            release.prepare()
            generate.assert_not_called()
        plan = json.loads(Path("plan.json").read_bytes())
        self.assertEqual(plan["notes"], markdown)
        module = "26.3-fabric"
        plan["targets"]["10.x"]["modules"][module] = dict(games=["26.3"], loader="fabric")
        jar, src = artifacts.filenames(module, TAG)
        self.assertTrue(artifacts.notes(plan, {jar: "example"}).startswith(markdown + "\n\n|"))
        files = {jar: Path(jar), src: Path(src)}
        for platform in ("modrinth", "curseforge"):
            with (self.subTest(platform=platform), patch.dict(os.environ, DRY_RUN="false", PLATFORM=platform,
                  MODRINTH_TOKEN="example", CURSEFORGE_TOKEN="example"), patch.object(mod_sites, "read_plan", return_value=plan),
                  patch.object(mod_sites, "inspect", return_value=([], files, {}, "digest")),
                  patch.object(mod_sites, "tag_record", return_value={"checksum": "digest"}),
                  patch.object(mod_sites, "require_published"), patch.object(mod_sites, platform) as publish):
                mod_sites.run()
                publish.assert_called_once()
                self.assertEqual(publish.call_args.args[4]["notes"],
                                 markdown + f"\n\nhttps://github.com/{plan['repo']}/releases/tag/{TAG}")

    def test_tag_must_match_run_source_and_version(self):
        record = dict(self.plan, targets={line: SHA for line in common.BRANCHES})
        for conflict in (dict(record, run="43"), dict(record, tag="1.2.1"), dict(record, targets={})):
            with (self.subTest(conflict=conflict), self.assertRaises(ValueError),
                  patch.object(common, "github", side_effect=[{"object": {"type": "tag", "sha": SHA}},
                                                           {"object": {"sha": SHA}, "message": json.dumps(conflict)}])):
                common.tag_record(self.plan)

    def test_release_notes_skip_other_branches_and_prereleases(self):
        previous = [dict(tag_name=t, draft=False, published_at=str(i), prerelease="+" in t)
                    for i, t in enumerate(("1.1.0-authlib-6.x", "1.1.0-authlib-1.x", "1.2.0+beta.1"))]
        with (patch.object(release, "pages", return_value=previous), patch.object(release, "github", side_effect=[
                {"status": "diverged"}, {"status": "ahead"}, {"body": "更新内容"}]) as api):
            self.assertEqual(release.generate_notes(TAG, SHA), "更新内容")
            self.assertEqual(api.call_args.args[1]["previous_tag_name"], "1.1.0-authlib-6.x")

    def test_expands_actual_module_expressions(self):
        catalog = ["1.14", "1.14.4", "1.15", "1.21.5", "1.21.8", "1.21.9", "1.21.11", "26.1", "26.1.2", "26.2"]
        for rule, expected in [("1.14.x", ["1.14", "1.14.4"]), ("1.15", ["1.15"]),
                               (">=1.21.5- <1.21.9", ["1.21.5", "1.21.8"]), (">=1.21.9 <26.1", ["1.21.9", "1.21.11"]),
                               (">=26.1 <26.2", ["26.1", "26.1.2"])]:
            with self.subTest(rule=rule):
                self.assertEqual(artifacts.game_versions(rule, catalog), expected)
        with self.assertRaises(ValueError):
            artifacts.game_versions("1.22.x", catalog)

    def test_authlib_10_plans_all_loaders_with_their_java_and_game_ranges(self):
        loaders = {"fabric": "0.20.1", "forge": "66.1.0", "neoforge": "26.3.0.100"}
        files = {"settings.json": json.dumps({"versions": ["26.3-" + loader for loader in loaders]}).encode()}
        for loader, version in loaders.items():
            files[f"versions/26.3-{loader}/gradle.properties"] = (
                f"dependencies.minecraft_dependency=>=26.3 <26.4\ndependencies.minecraft_version=26.3\n"
                f"action.minecraft_version=26.3\naction.mod_loader={loader}\naction.loader_version={version}\n"
                "action.java_version=25\n").encode()
        with patch.object(artifacts, "contents") as remote:
            modules = artifacts.modules(SHA, ["26.4", "26.3.1", "26.3", "26.2"], read=lambda path, sha: files[path])
            remote.assert_not_called()
        for loader, version in loaders.items():
            with self.subTest(loader=loader):
                module = modules["26.3-" + loader]
                self.assertEqual(module["games"], ["26.3", "26.3.1"])
                self.assertEqual((module["loader"], module["loader_version"], module["java"]), (loader, version, "25"))

    def test_only_neoforge_accepts_beta_loader_versions(self):
        def module(loader, version):
            name = f"1.21.2-{loader}"
            settings = json.dumps({"versions": [name]}).encode()
            props = (f"dependencies.minecraft_dependency=1.21.2\ndependencies.minecraft_version=1.21.2\n"
                     f"action.minecraft_version=1.21.2\naction.mod_loader={loader}\naction.loader_version={version}\n"
                     "action.java_version=21\n").encode()
            with patch.object(artifacts, "contents", side_effect=[settings, props]):
                return artifacts.modules(SHA, ["1.21.2"])[name]

        self.assertEqual(module("neoforge", "21.2.1-beta")["loader_version"], "21.2.1-beta")
        for loader, version in [("forge", "21.2.1-beta"), ("fabric", "0.17.2-beta"),
                                ("neoforge", "21.2.1-beta+foo"), ("neoforge", "21.2.1-beta/../foo")]:
            with self.subTest(loader=loader, version=version), self.assertRaises(ValueError):
                module(loader, version)

    def test_unsafe_module_metadata_is_rejected(self):
        props = (b"dependencies.minecraft_dependency=1.14.x\ndependencies.minecraft_version=1.14.4\n"
                 b"action.minecraft_version=1.14.4\naction.mod_loader=forge\naction.loader_version=28.2.28\n"
                 b"action.java_version=8.0.312\naction.extra_mods=mixinbootstrap:1.1.0\n")
        settings = b'{"versions":["1.14.4-forge"]}'
        with patch.object(artifacts, "contents", side_effect=[settings, props]):
            module = artifacts.modules(SHA, ["1.14.4"])["1.14.4-forge"]
            self.assertEqual(module["extra"], "mixinbootstrap:1.1.0")
            self.assertEqual(module["java"], "8.0.312")
        for bad in (props.replace(b"8.0.312", b"$(example)"), props.replace(b"mixinbootstrap", b"../example")):
            with patch.object(artifacts, "contents", side_effect=[settings, bad]), self.assertRaises(ValueError):
                artifacts.modules(SHA, ["1.14.4"])

    def test_identical_sources_retain_their_own_module_and_revision(self):
        root = Path("build/libs")
        root.mkdir(parents=True)
        (root / "source.sha").write_text(SHA)
        modules = {f"{game}-fabric": dict(game=game, loader="fabric", loader_version="0.20.1")
                   for game in ("26.1.2", "26.2")}
        target = dict(sha=SHA, modules=modules)
        archives = {}
        for module in modules:
            path = root / artifacts.filenames(module, TAG)[1]
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr("Example.java", b"class Example {}")
            archives[module] = path
        artifacts.add_source_metadata(root, TAG, target)
        self.assertEqual(len({common.digest(path) for path in archives.values()}), 2)
        for module, path in archives.items():
            with zipfile.ZipFile(path) as archive:
                self.assertEqual(archive.read("Example.java"), b"class Example {}")
                info = json.loads(archive.read(artifacts.SOURCE_METADATA))
                self.assertEqual(info, dict(modules[module], module=module, version=TAG, commit=SHA))
        with self.assertRaises(ValueError):
            artifacts.add_source_metadata(root, TAG, target)

    def test_verification_detects_source_drift_and_bad_jar_metadata(self):
        module = "1.16.5-fabric"
        config = dict(game="1.16.5", games=["1.16.5"], loader="fabric", loader_version="0.18.4", java="11")
        plan = dict(self.plan, targets={"2.x-4.x": dict(sha=SHA, modules={module: config})})
        root = Path("artifacts/release-2.x-4.x")
        root.mkdir(parents=True)
        (root / "source.sha").write_text(SHA)
        jar, src = artifacts.filenames(module, TAG)
        with zipfile.ZipFile(root / jar, "w") as archive:
            archive.writestr("fabric.mod.json", json.dumps(dict(id="multiyggdrasil", version=TAG)))
            archive.writestr("com/qiushui1012/lib/qualia/ini/Ini.class", b"ini")
            archive.writestr(artifacts.MAIN_CLASS, bytes.fromhex("cafebabe0000003c"))
        with zipfile.ZipFile(root / src, "w") as archive:
            archive.writestr("Example.java", b"class Example {}")
        with self.assertRaisesRegex(ValueError, "源码包构建记录"):
            artifacts.inspect(plan)
        artifacts.add_source_metadata(root, TAG, plan["targets"]["2.x-4.x"])
        tests, _, _, checksum = artifacts.inspect(plan)
        self.assertEqual(tests[0]["java"], "16")
        self.assertEqual(tests[0]["checksum"], common.digest(root / jar))
        with zipfile.ZipFile(root / src, "a") as archive:
            archive.writestr("Other.java", b"class Other {}")
        self.assertNotEqual(artifacts.inspect(plan)[3], checksum)
        with self.assertRaises(ValueError):
            artifacts.check_jar(root / jar, config, "1.2.1")
        (root / "source.sha").write_text("b" * 40)
        with self.assertRaises(ValueError):
            artifacts.inspect(plan)

    def test_draft_resumes_partial_upload_and_refuses_conflicts(self):
        draft = dict(id=1, draft=True, tag_name=TAG)
        expected = {"a.jar": "sha256:a", "b.jar": "sha256:b"}
        assets = [dict(name="a.jar", state="uploaded", digest=expected["a.jar"])]
        with patch.object(release, "pages", side_effect=lambda _: iter(assets)), patch.object(release, "gh") as gh:
            gh.side_effect = lambda *args: assets.append(dict(name=args[-1], state="uploaded", digest=expected[args[-1]]))
            for _ in range(2):
                release.upload_assets(draft, {n: n for n in expected}, expected)
            gh.assert_called_once_with("release", "upload", TAG, "b.jar")
            assets[0]["digest"] = "changed"
            with self.assertRaises(ValueError):
                release.upload_assets(draft, {}, expected)

    def test_unverified_bundle_cannot_create_tags(self):
        with (patch.object(release, "read_plan", return_value=self.plan),
              patch.object(release, "inspect", return_value=([], {}, {}, "changed")),
              patch.dict(os.environ, TESTED_SHA256="original"), patch.object(release, "github") as api):
            with self.assertRaises(ValueError):
                release.publish()
            api.assert_not_called()

    def test_github_publication_type_and_tag_digest(self):
        for tag, prerelease in ((TAG, False), (TAG + "+pre-release.2", True)):
            plan = dict(self.plan, tag=tag)
            draft = dict(id=2, tag_name=tag, draft=True, prerelease=prerelease)
            calls = [{"sha": "object"}, {}, draft, {"html_url": "example"}]
            with (self.subTest(tag=tag), patch.object(release, "read_plan", return_value=plan),
                  patch.object(release, "inspect", return_value=([{"jar": "a.jar"}], {}, {"a.jar": "a"}, "digest")),
                  patch.dict(os.environ, TESTED_SHA256="digest"), patch.object(release, "tag_record", return_value=None),
                  patch.object(release, "find_release", return_value=None), patch.object(release, "upload_assets") as upload,
                  patch.object(release, "github", side_effect=calls) as api):
                release.publish()
                marker = json.loads(api.call_args_list[0].args[1]["message"])
                self.assertEqual((marker["tag"], marker["checksum"]), (tag, "digest"))
                self.assertEqual(api.call_args_list[2].args[1]["prerelease"], prerelease)
                upload.assert_called_once_with(draft, {}, {"a.jar": "sha256:a"})
                self.assertEqual(api.call_args.args[1]["make_latest"], str(not prerelease).lower())

    def test_modrinth_recovers_only_if_all_remote_files_match(self):
        primary, sources = Path("a.jar"), Path("a-sources.jar")
        primary.write_bytes(b"jar")
        sources.write_bytes(b"src")
        remote = dict(id="Ab12Cd34", project_id=mod_sites.PROJECT, version_number=TAG, version_type="release",
                      loaders=["fabric"], game_versions=["1.21.5"], files=[
                          dict(filename=p.name, hashes={"sha512": common.digest(p, "sha512")}, primary=p == primary)
                          for p in (primary, sources)])
        args = (SHA, "example", "token", dict(games=["1.21.5"], loader="fabric"),
                dict(tag=TAG, kind="release", notes="notes", name="example"), primary, sources)
        ledger = [status()]
        with (patch.object(mod_sites, "pages", return_value=ledger),
              patch.object(mod_sites, "record") as record, patch.object(mod_sites, "multipart") as upload,
              patch.object(mod_sites, "urlopen") as request):
            request.return_value.__enter__.return_value.read.side_effect = lambda: json.dumps(remote).encode()
            self.assertEqual(mod_sites.modrinth(*args), "Ab12Cd34")
            ledger[0] = status(state="success", description="Ab12Cd34")
            self.assertEqual(mod_sites.modrinth(*args), "Ab12Cd34")
            remote["id"] = "Ef12Gh34"
            with self.assertRaises(ValueError):
                mod_sites.modrinth(*args)
            remote["id"] = "Ab12Cd34"
            remote["files"][1]["hashes"]["sha512"] = "changed"
            with self.assertRaises(ValueError):
                mod_sites.modrinth(*args)
            request.side_effect = common.HTTPError("https://api.modrinth.com", 404, "Not found", {}, None)
            with self.assertRaises(ValueError):
                mod_sites.modrinth(*args)
            record.assert_called_once_with(SHA, "example", "success", "Ab12Cd34")
            upload.assert_not_called()

    def test_ambiguous_upload_requires_authoritative_receipt(self):
        upload = Mock()
        with (patch.object(mod_sites, "pages", return_value=[status()]), patch.object(mod_sites, "record"),
              patch.object(mod_sites, "recovery") as recovery):
            with self.assertRaises(ValueError):
                mod_sites.send(SHA, "example", upload)
            recovery.assert_called_once_with(SHA, "example", 101)
            self.assertEqual(mod_sites.send(SHA, "example", upload, lambda: "Ab12Cd34"), "Ab12Cd34")
            upload.assert_not_called()

    def test_conflicting_statuses_and_bad_file_ids_cannot_authorize_upload(self):
        upload = Mock()
        invalid = [status(state="success", description=value) for value in ("0", "-5", "01", "abc", "1 2", None)]
        invalid.extend([status(target_url="https://github.com/example/MultiYggdrasil/actions/runs/43"),
                        status(creator={"type": "Bot", "login": "github-actions[bot]", "id": 9}),
                        status(state="failure", description="unexpected")])
        for row in invalid:
            with (self.subTest(row=row), patch.object(mod_sites, "pages", return_value=[row]),
                  patch.object(mod_sites, "record") as record, self.assertRaises(ValueError)):
                mod_sites.send(SHA, "example", upload)
            record.assert_not_called()
        upload.assert_not_called()

    def test_manual_recovery_requires_current_pending_id_and_maintainer(self):
        actor = dict(login="example", id=7, type="User")
        manual = status(state="success", description="manual:101:7382", creator=actor)
        ledger = [manual, status()]
        upload = Mock(return_value="7383")
        with (patch.object(mod_sites, "pages", return_value=ledger), patch.object(mod_sites, "record"),
              patch.object(mod_sites, "github", return_value=dict(user=actor, role_name="maintain")) as permission):
            self.assertEqual(mod_sites.send(SHA, "example", upload), "7382")
            permission.assert_called_once_with("collaborators/example/permission")
            for change in (dict(description="manual:100:7382"), dict(target_url="other"),
                           dict(state="failure", description="manual:101:retry"), dict(description="manual:101:0")):
                ledger[0] = dict(manual, **change)
                with self.subTest(change=change), self.assertRaises(ValueError):
                    mod_sites.send(SHA, "example", upload)
            ledger[0] = dict(manual, state="failure", description="manual:101:absent")
            permission.return_value = dict(user=actor, role_name="write")
            with self.assertRaises(ValueError):
                mod_sites.send(SHA, "example", upload)
            permission.return_value = dict(user=actor, role_name="admin")
            with self.assertRaises(ValueError):
                mod_sites.send(SHA, "example", upload, lambda: None)
            upload.assert_not_called()
            self.assertEqual(mod_sites.send(SHA, "example", upload), "7383")
            upload.assert_called_once()
            ledger[1] = status(state="success", description="7383")
            with self.assertRaises(ValueError):
                mod_sites.send(SHA, "example", upload)

    def test_curseforge_resumes_only_rejected_attachment(self):
        ledger = {}

        def record(sha, context, state, description):
            ledger[context] = status(context, state, description)

        args = (SHA, "example", "token", dict(loader="neoforge", games=["1.21.5", "1.21.6"]),
                dict(name="example", notes="notes", kind="release"), Path("a.jar"), Path("a-sources.jar"))
        with (patch.object(mod_sites, "record", side_effect=record), patch.object(mod_sites, "pages", return_value=ledger.values()),
              patch.object(mod_sites, "multipart", side_effect=["17", mod_sites.Rejected("HTTP 429"), "18"]) as upload):
            with self.assertRaises(mod_sites.Rejected):
                mod_sites.curseforge(*args)
            for _ in range(2):
                self.assertEqual(mod_sites.curseforge(*args), "17, 18")
            self.assertEqual(upload.call_count, 3)
            self.assertEqual(upload.call_args.args[3]["parentFileID"], 17)

    def test_distribution_needs_matching_public_release(self):
        public = dict(tag_name=TAG, draft=False, prerelease=False, published_at="example")
        with (patch.dict(os.environ, DRY_RUN="false", PLATFORM="curseforge", CURSEFORGE_TOKEN="example"),
              patch.object(mod_sites, "read_plan", return_value=self.plan),
              patch.object(mod_sites, "inspect", return_value=([], {}, {}, "digest")),
              patch.object(mod_sites, "tag_record", return_value={"checksum": "digest"}),
              patch.object(common, "github", return_value=public) as api):
            mod_sites.run()
            api.assert_called_once_with("releases/tags/" + TAG, missing=True)
            for bad in (None, dict(public, draft=True), dict(public, tag_name="1.0.0"),
                        dict(public, prerelease=True), dict(public, published_at=None)):
                api.return_value = bad
                with self.subTest(bad=bad), self.assertRaises(ValueError):
                    mod_sites.run()

    def test_authlib_10_bump_targets_its_own_locked_commit(self):
        locked = "b" * 40
        self.plan["targets"]["10.x"]["sha"] = locked
        replies = [{"object": {"sha": locked}}, [], None, {"tree": {"sha": "tree"}},
                   {"sha": "updated"}, {"sha": "bump"}, {}, {"html_url": "example"}]
        with (patch.dict(os.environ, LINE="10.x"), patch.object(release, "read_plan", return_value=self.plan),
              patch.object(release, "tag_record", return_value=True), patch.object(release, "require_published"),
              patch.object(release, "contents", return_value=b"mod.version=1.2.0") as contents,
              patch.object(release, "github", side_effect=replies) as api):
            release.bump()
        contents.assert_called_once_with("gradle.properties", locked)
        writes = {call.args[0]: call.args[1] for call in api.call_args_list if len(call.args) == 2}
        self.assertEqual(writes["git/commits"]["parents"], [locked])
        self.assertEqual(writes["pulls"]["base"], "dev/authlib-10.x")
        self.assertEqual(writes["pulls"]["head"], f"release-bump/{TAG}/authlib-10.x")

    def test_already_bumped_version_still_requires_related_history(self):
        with (patch.object(release, "read_plan", return_value=self.plan), patch.object(release, "require_published"),
              patch.object(release, "tag_record", return_value=True),
              patch.object(release, "contents", return_value=b"mod.version=1.2.1"),
              patch.object(release, "github", side_effect=[{"object": {"sha": "b" * 40}}, {"status": "diverged"}]),
              self.assertRaisesRegex(ValueError, "历史已变化")):
            release.bump()

    def test_bump_reuses_pr_and_rejects_remote_changes(self):
        props = b"# Version\r\nmod.version = 1.2.0\r\nfoo=bar\r\n"
        files = {SHA: props}
        refs, prs = [], []

        def api(path, data=None, **kwargs):
            if path.startswith("git/ref/heads/dev/"):
                return {"object": {"sha": SHA}}
            if path.startswith("git/ref/heads/release-bump/"):
                return refs[0] if refs else None
            if path.startswith("pulls?"):
                return prs
            if path == "git/commits/" + SHA:
                return {"tree": {"sha": "tree"}}
            if path == "git/trees":
                files["bump"] = data["tree"][0]["content"].encode()
                return {"sha": "updated"}
            if path == "git/commits":
                return {"sha": "bump"}
            if path == "git/refs":
                refs.append({"object": {"sha": "bump"}})
                return refs[0]
            if path == "pulls":
                prs.append(dict(data, state="open", head={"sha": "bump"}, html_url="example"))
                return prs[0]
            if path == "commits/bump":
                return {"parents": [{"sha": SHA}], "files": [{"filename": "gradle.properties"}],
                        "commit": {"message": prs[0]["title"]}}
            self.fail(path)

        with (patch.object(release, "read_plan", return_value=self.plan), patch.object(release, "github", side_effect=api),
              patch.object(release, "tag_record", return_value=True), patch.object(release, "require_published"),
              patch.object(release, "contents", side_effect=lambda _, sha: files[sha])):
            release.bump()
            release.bump()
            self.assertEqual((len(refs), len(prs)), (1, 1))
            self.assertEqual(files["bump"], props.replace(b"1.2.0", b"1.2.1"))
            files["bump"] += b"other=1"
            with self.assertRaises(ValueError):
                release.bump()
            files[SHA] = props.replace(b"1.2.0", b"1.3.0")
            with self.assertRaises(ValueError):
                release.bump()
            self.plan["tag"] = TAG + "+rc.1"
            with self.assertRaises(ValueError):
                release.bump()
