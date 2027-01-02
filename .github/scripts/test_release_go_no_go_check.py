import importlib.util
import os
import tempfile
import unittest


SCRIPT = os.path.join(
    os.path.dirname(__file__), "release-go-no-go-check.py"
)
SPEC = importlib.util.spec_from_file_location("release_go_no_go_check", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class ReleaseGoNoGoCheckTests(unittest.TestCase):
    def test_accepts_valid_digest_artifact(self):
        digest = "sha256:" + ("a" * 64)
        ref = f"ghcr.io/example/account-service@{digest}"
        with tempfile.TemporaryDirectory() as temp:
            path = os.path.join(temp, "digests.json")
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(
                    '{"git_sha":"'
                    + ("b" * 40)
                    + '","images":{"account-service":'
                    '{"image":"ghcr.io/example/account-service","digest":"'
                    + digest
                    + '","immutable_ref":"'
                    + ref
                    + '"}}}'
                )
            self.assertEqual(MODULE.validate_digest_artifact(path), [])

    def test_rejects_invalid_digest_artifact(self):
        with tempfile.TemporaryDirectory() as temp:
            path = os.path.join(temp, "digests.json")
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(
                    '{"git_sha":"bad","images":{"account-service":'
                    '{"image":"ghcr.io/example/account-service","digest":"bad",'
                    '"immutable_ref":"bad"}}}'
                )
            problems = MODULE.validate_digest_artifact(path)
            self.assertTrue(problems)

    def test_detects_manifest_placeholder_secret(self):
        with tempfile.TemporaryDirectory() as temp:
            deploy = os.path.join(temp, "deploy", "kubernetes", "local")
            os.makedirs(deploy)
            path = os.path.join(deploy, "service.yaml")
            with open(path, "w", encoding="utf-8") as handle:
                handle.write("password: replace-with-secret\n")
            problems = MODULE.scan_manifest_secrets(temp)
            self.assertTrue(any("secret-like value" in item for item in problems))

    def test_accepts_clean_manifest(self):
        with tempfile.TemporaryDirectory() as temp:
            deploy = os.path.join(temp, "deploy", "kubernetes", "local")
            os.makedirs(deploy)
            path = os.path.join(deploy, "service.yaml")
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(
                    "env:\n"
                    "  - name: APP_PASSWORD\n"
                    "    valueFrom:\n"
                    "      secretKeyRef:\n"
                    "        name: app-secret\n"
                    "        key: password\n"
                )
            self.assertEqual(MODULE.scan_manifest_secrets(temp), [])


if __name__ == "__main__":
    unittest.main()
