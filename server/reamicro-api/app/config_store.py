import json
import os
import fcntl
import tempfile
from contextlib import contextmanager
from copy import deepcopy
from typing import Any

from app import runtime
from app.storage import merge_document_changes


class ConfigSnapshot(dict[str, Any]):
    def __init__(self, values: dict[str, Any]):
        super().__init__(values)
        self.baseline = deepcopy(values)


@contextmanager
def config_file_lock(exclusive: bool = False):
    runtime.CONFIG_ROOT.mkdir(parents=True, exist_ok=True)
    with (runtime.CONFIG_ROOT / ".server-config.lock").open("a+b") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX if exclusive else fcntl.LOCK_SH)
        try:
            yield
        finally:
            fcntl.flock(lock, fcntl.LOCK_UN)


def read_stored_config() -> dict[str, Any]:
    if not runtime.CONFIG_PATH.is_file():
        return {}
    stored = json.loads(runtime.CONFIG_PATH.read_text(encoding="utf-8"))
    if not isinstance(stored, dict):
        raise ValueError("服务器配置必须是对象")
    return stored


def bounded_config_int(value: Any, default: int, minimum: int) -> int:
    try:
        return max(int(value), minimum)
    except (TypeError, ValueError, OverflowError):
        return default


def merchant_transport_preference(request: dict[str, Any]) -> int | None:
    """Missing/blank inherits the last trip, zero travels without a vehicle."""
    value = request.get("merchantTransportId")
    if value is None or isinstance(value, str) and not value.strip():
        return None
    text = str(value).strip()
    if not text.isascii() or not text.isdecimal() or len(text) > 19:
        return -1
    number = int(text)
    return number if number <= 2**63 - 1 else -1


def public_merchant_transport(request: dict[str, Any]) -> dict[str, Any]:
    selected = merchant_transport_preference(request)
    return {"merchantTransportSpecified": False} if selected is None else {
        "merchantTransportSpecified": True, "merchantTransportId": selected,
    }


def normalized_config_list(value: Any) -> list[str]:
    if isinstance(value, str):
        values = value.replace("\r", "\n").replace(",", "\n").splitlines()
    elif isinstance(value, (list, tuple, set)):
        values = value
    else:
        values = []
    return sorted({str(item).strip() for item in values if str(item).strip()})


def default_config() -> dict[str, Any]:
    return {
        "serverId": os.getenv("REAMICRO_SERVER_ID", "reamicro-api"),
        "apiKey": os.getenv("REAMICRO_API_KEY", ""),
        "apiKeyRecords": [],
        "secretKey": os.getenv("REAMICRO_SECRET_KEY", ""),
        "allowPublic": runtime.env_bool("REAMICRO_ALLOW_PUBLIC", True),
        "authMode": os.getenv("REAMICRO_AUTH_MODE", ""),
        "features": sorted(runtime.DEFAULT_FEATURES),
        "minModuleVersion": os.getenv("REAMICRO_MIN_MODULE_VERSION", "2.0.0"),
        "signingPublicKey": os.getenv("REAMICRO_SIGNING_PUBLIC_KEY", ""),
        "githubRepository": os.getenv("REAMICRO_GITHUB_REPOSITORY", "YGHFv/ReaMicro-Extend"),
        "githubToken": os.getenv("REAMICRO_GITHUB_TOKEN", ""),
        "githubIncludePrerelease": runtime.env_bool("REAMICRO_GITHUB_INCLUDE_PRERELEASE", False),
        "releaseSyncSeconds": bounded_config_int(os.getenv("REAMICRO_RELEASE_SYNC_SECONDS", "1800"), 1800, 300),
        "releaseVersionCode": bounded_config_int(os.getenv("REAMICRO_RELEASE_VERSION_CODE", "0"), 0, 0),
        "serverSnapshotEnabled": runtime.env_bool("REAMICRO_SERVER_SNAPSHOT_ENABLED", True),
        "serverSnapshotSeconds": bounded_config_int(os.getenv("REAMICRO_SERVER_SNAPSHOT_SECONDS", "86400"), 86400, 3600),
        "serverSnapshotRetention": bounded_config_int(os.getenv("REAMICRO_SERVER_SNAPSHOT_RETENTION", "30"), 30, 3),
        "accounts": {},
        "primaryAdmin": {},
        "adminAccounts": {},
        "hostAccountAllowlist": [],

        "auditMaxMb": bounded_config_int(os.getenv("REAMICRO_AUDIT_MAX_MB", "32"), 32, 1),
        "auditKeepFiles": bounded_config_int(os.getenv("REAMICRO_AUDIT_KEEP_FILES", "3"), 3, 0),
        "taskLogMaxKb": bounded_config_int(os.getenv("REAMICRO_TASK_LOG_MAX_KB", "512"), 512, 16),
        "packageHistoryKeep": bounded_config_int(os.getenv("REAMICRO_PACKAGE_HISTORY_KEEP", "10"), 10, 1),
        "moduleUploadEnabled": runtime.env_bool("REAMICRO_MODULE_UPLOAD_ENABLED", False),
        "moduleUploadAllowlist": [],
        "moduleUploadKinds": sorted(runtime.MODULE_UPLOAD_DEFAULT_KINDS),
    }


def load_config() -> dict[str, Any]:
    with runtime.config_lock, config_file_lock():
        config = default_config()
        auth_mode_explicit = False
        stored = read_stored_config()
        config.update(stored)
        auth_mode_explicit = str(stored.get("authMode", "")).strip() in {"public", "api_key", "account", "host_account_allowlist"}
        config["features"] = normalized_config_list(config.get("features", []))
        config["releaseSyncSeconds"] = bounded_config_int(config.get("releaseSyncSeconds", 1800), 1800, 300)
        config["serverSnapshotSeconds"] = bounded_config_int(config.get("serverSnapshotSeconds", 86400), 86400, 3600)
        config["serverSnapshotRetention"] = bounded_config_int(config.get("serverSnapshotRetention", 30), 30, 3)
        config["accounts"] = config.get("accounts", {}) if isinstance(config.get("accounts", {}), dict) else {}
        config["apiKeyRecords"] = config.get("apiKeyRecords", []) if isinstance(config.get("apiKeyRecords", []), list) else []
        config["primaryAdmin"] = config.get("primaryAdmin", {}) if isinstance(config.get("primaryAdmin", {}), dict) else {}
        config["adminAccounts"] = config.get("adminAccounts", {}) if isinstance(config.get("adminAccounts", {}), dict) else {}
        config["hostAccountAllowlist"] = normalized_config_list(config.get("hostAccountAllowlist", []))
        for key, default, minimum in (
            ("auditMaxMb", 32, 1), ("auditKeepFiles", 3, 0),
            ("taskLogMaxKb", 512, 16), ("packageHistoryKeep", 10, 1),
        ):
            config[key] = bounded_config_int(config.get(key, default), default, minimum)
        config["moduleUploadEnabled"] = bool(config.get("moduleUploadEnabled", False))
        config["moduleUploadAllowlist"] = normalized_config_list(config.get("moduleUploadAllowlist", []))
        config["moduleUploadKinds"] = module_upload_kinds(config.get("moduleUploadKinds"))
        if config.get("authMode") not in {"public", "api_key", "account", "host_account_allowlist"}:
            config["authMode"] = infer_auth_mode(config)
        config["_authModeExplicit"] = auth_mode_explicit
        return ConfigSnapshot(config)


def save_config(next_config: dict[str, Any]) -> dict[str, Any]:
    with runtime.config_lock, config_file_lock(exclusive=True):
        runtime.CONFIG_ROOT.mkdir(parents=True, exist_ok=True)
        current = default_config()
        current.update(read_stored_config())
        if isinstance(next_config, ConfigSnapshot):
            safe = merge_document_changes(next_config.baseline, next_config, current)
        else:
            safe = {**current, **next_config}
        # Retain keys needed by in-flight writers and older ciphertext while a rotation
        # re-encrypts documents. Publishing a new key can never make the old data unreadable.
        previous_key = str(current.get("secretKey", "")) or runtime.SECRET_KEY or runtime.ADMIN_PASSWORD
        history = [
            key for values in (current.get("secretKeyHistory", []), safe.get("secretKeyHistory", []))
            if isinstance(values, list) for key in values if isinstance(key, str) and key
        ]
        if previous_key and previous_key != str(safe.get("secretKey", "")):
            history.append(previous_key)
        if history:
            safe["secretKeyHistory"] = list(dict.fromkeys(history))
        safe["features"] = normalized_config_list(safe.get("features", []))
        safe["releaseSyncSeconds"] = bounded_config_int(safe.get("releaseSyncSeconds", 1800), 1800, 300)
        safe["serverSnapshotSeconds"] = bounded_config_int(safe.get("serverSnapshotSeconds", 86400), 86400, 3600)
        safe["serverSnapshotRetention"] = bounded_config_int(safe.get("serverSnapshotRetention", 30), 30, 3)
        safe["accounts"] = safe.get("accounts", {}) if isinstance(safe.get("accounts", {}), dict) else {}
        safe["apiKeyRecords"] = safe.get("apiKeyRecords", []) if isinstance(safe.get("apiKeyRecords", []), list) else []
        safe["primaryAdmin"] = safe.get("primaryAdmin", {}) if isinstance(safe.get("primaryAdmin", {}), dict) else {}
        safe["adminAccounts"] = safe.get("adminAccounts", {}) if isinstance(safe.get("adminAccounts", {}), dict) else {}
        safe["hostAccountAllowlist"] = normalized_config_list(safe.get("hostAccountAllowlist", []))
        for key, default, minimum in (
            ("auditMaxMb", 32, 1), ("auditKeepFiles", 3, 0),
            ("taskLogMaxKb", 512, 16), ("packageHistoryKeep", 10, 1),
        ):
            safe[key] = bounded_config_int(safe.get(key, default), default, minimum)
        safe["moduleUploadEnabled"] = bool(safe.get("moduleUploadEnabled", False))
        safe["moduleUploadAllowlist"] = normalized_config_list(safe.get("moduleUploadAllowlist", []))
        safe["moduleUploadKinds"] = module_upload_kinds(safe.get("moduleUploadKinds"))
        if safe.get("authMode") not in {"public", "api_key", "account", "host_account_allowlist"}:
            safe["authMode"] = infer_auth_mode(safe)
        safe.pop("_authModeExplicit", None)
        temporary = None
        try:
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=runtime.CONFIG_ROOT,
                                             prefix=".server-", delete=False) as output:
                temporary = runtime.CONFIG_ROOT / os.path.basename(output.name)
                json.dump(safe, output, ensure_ascii=False, indent=2)
                output.flush()
                os.fsync(output.fileno())
            temporary.replace(runtime.CONFIG_PATH)
        finally:
            if temporary is not None:
                temporary.unlink(missing_ok=True)
        return ConfigSnapshot(safe)


def api_key_auth_configured(config: dict[str, Any]) -> bool:
    if str(config.get("apiKey", "")):
        return True
    return any(
        isinstance(record, dict) and record.get("enabled", True) and str(record.get("digest", ""))
        for record in config.get("apiKeyRecords", [])
    )


def infer_auth_mode(config: dict[str, Any]) -> str:

    if config.get("hostAccountAllowlist"):
        return "host_account_allowlist"
    if config.get("accounts"):
        return "account"
    if api_key_auth_configured(config):
        return "api_key"
    return "public"


def active_auth_mode(config: dict[str, Any]) -> str:
    mode = str(config.get("authMode") or infer_auth_mode(config))
    if mode == "public" and not config.get("_authModeExplicit") and (api_key_auth_configured(config) or config.get("accounts") or config.get("hostAccountAllowlist")):
        return infer_auth_mode(config)
    return mode if mode in {"public", "api_key", "account", "host_account_allowlist"} else "api_key"


def configured_auth_modes(config: dict[str, Any]) -> list[str]:
    return [active_auth_mode(config)]


def module_upload_kinds(value: Any) -> list[str]:

    values = {item for item in normalized_config_list(value) if item in runtime.MODULE_UPLOAD_DEFAULT_KINDS}
    return sorted(values or runtime.MODULE_UPLOAD_DEFAULT_KINDS)


module_upload_kinds_form = module_upload_kinds


def public_server_capabilities(config: dict[str, Any]) -> dict[str, Any]:
    modes = configured_auth_modes(config)
    return {
        "apiVersion": runtime.API_VERSION,
        "serverId": config["serverId"],
        "features": config["features"],
        "authModes": modes,
        "authMode": modes[0] if len(modes) == 1 else "multiple",
        "authRequired": modes != ["public"],
        "allowPublic": "public" in modes,
        "authMethods": ["apiKey", "account", "hostAccount", "public"],
        "packageSchemaVersions": [1],
        "taskTypes": ["http", "yeshe_checkin", "yeshe_draw_card", "cloud_auto_read", "traveling_merchant"],
        "maxUploadSize": 50 * 1024 * 1024,
        "minModuleVersion": config["minModuleVersion"],
        "signingPublicKey": config["signingPublicKey"],
        "moduleUploadEnabled": bool(config.get("moduleUploadEnabled", False)),
        "moduleUploadKinds": module_upload_kinds(config.get("moduleUploadKinds")),
        "moduleUploadMaxSize": runtime.MODULE_UPLOAD_MAX_BYTES,
    }
