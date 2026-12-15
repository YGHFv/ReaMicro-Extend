import hashlib
import secrets
import shutil
from typing import Any

from app import runtime
from app.audit import audit_event
from app.config_store import bounded_config_int
from app.crypto import decrypt_secret, encrypt_secret


def load_tasks() -> dict[str, dict[str, Any]]:
    return runtime.get_state_store().load_namespace("tasks")


def save_tasks(tasks: dict[str, dict[str, Any]]) -> None:
    runtime.get_state_store().save_namespace("tasks", tasks)


def load_notifications() -> dict[str, dict[str, Any]]:
    return runtime.get_state_store().load_namespace("notifications")


def save_notifications(items: dict[str, dict[str, Any]]) -> None:
    runtime.get_state_store().save_namespace("notifications", items)


def load_presence() -> dict[str, dict[str, Any]]:
    return runtime.get_state_store().load_namespace("presence")


def save_presence(items: dict[str, dict[str, Any]]) -> None:
    runtime.get_state_store().save_namespace("presence", items)


def load_credentials() -> dict[str, dict[str, Any]]:
    return runtime.get_state_store().load_namespace("credentials")


def save_credentials(credentials: dict[str, dict[str, Any]]) -> None:
    runtime.get_state_store().save_namespace("credentials", credentials)


def remove_credential_documents(values, credential_id: str, owner: str | None = None) -> int | None:
    credential = values["credentials"].get(credential_id)
    if credential is None or (owner is not None and credential.get("owner") != owner):
        return None
    values["credentials"].pop(credential_id)
    affected = 0
    for task in values["tasks"].values():
        if task.get("owner") == credential.get("owner") and task_credential_id(task) == credential_id:
            task.update(enabled=False, status="paused", nextRunAt=0, lastMessage="关联的阅微凭据已删除")
            affected += 1
    return affected


def owner_host_account_id(owner: str) -> str:
    marker = ":host:"
    if marker in owner:
        return owner.rsplit(marker, 1)[1]
    if owner.startswith("host:"):
        return owner.split(":", 1)[1]
    if owner.startswith("host-public:"):
        return owner.split(":", 1)[1]
    return ""


def canonical_owner_of(owner: str) -> str:

    account_id = owner_host_account_id(str(owner or ""))
    return f"host:{account_id}" if account_id else str(owner or "")


def legacy_owner_identities(canonical: str) -> list[str]:

    account_id = owner_host_account_id(canonical)
    if not account_id:
        return []
    return [f"host-public:{account_id}", f"host:{account_id}"]


def canonicalize_owner_identities() -> dict[str, int]:

    stats = {"credentials": 0, "tasks": 0, "notifications": 0, "presence": 0, "backups": 0}

    credentials = load_credentials()
    for item in credentials.values():
        if isinstance(item, dict):
            canonical = canonical_owner_of(str(item.get("owner", "")))
            if canonical and canonical != item.get("owner"):
                item["owner"] = canonical
                stats["credentials"] += 1
    if stats["credentials"]:
        save_credentials(credentials)

    tasks = load_tasks()
    for task in tasks.values():
        canonical = canonical_owner_of(str(task.get("owner", "")))
        if canonical and canonical != task.get("owner"):
            task["owner"] = canonical
            stats["tasks"] += 1
    if stats["tasks"]:
        save_tasks(tasks)

    notifications = load_notifications()
    for item in notifications.values():
        canonical = canonical_owner_of(str(item.get("owner", "")))
        if canonical and canonical != item.get("owner"):
            item["owner"] = canonical
            stats["notifications"] += 1
    if stats["notifications"]:
        save_notifications(notifications)


    presence = load_presence()
    merged: dict[str, dict[str, Any]] = {}
    for key, item in presence.items():
        if not isinstance(item, dict):
            continue
        canonical = canonical_owner_of(str(item.get("owner", key)))
        if not canonical:
            continue
        item["owner"] = canonical
        existing = merged.get(canonical)
        if existing is None:
            merged[canonical] = item
            continue
        stats["presence"] += 1
        if bounded_config_int(item.get("lastSeenAt", 0), 0, 0) >= bounded_config_int(existing.get("lastSeenAt", 0), 0, 0):
            merged[canonical] = item
    if stats["presence"] or set(merged) != set(presence):
        presence.clear()
        presence.update(merged)
        save_presence(presence)

    stats["backups"] = migrate_legacy_backup_dirs()
    if any(stats.values()):
        audit_event("owner_identity_canonicalized", metadata=stats)
    return stats


def migrate_legacy_backup_dirs() -> int:

    moved = 0
    accounts = {
        owner_host_account_id(str(item.get("owner", "")))
        for source in (load_credentials().values(), load_tasks().values(), load_presence().values())
        for item in source
        if isinstance(item, dict)
    }
    for account_id in {value for value in accounts if value}:
        canonical_dir_name = backup_owner_dir_name(f"host:{account_id}")
        for legacy in legacy_owner_identities(f"host:{account_id}"):
            legacy_dir_name = backup_owner_dir_name(legacy)
            if legacy_dir_name == canonical_dir_name:
                continue
            for root in (runtime.BACKUP_ROOT, runtime.SECRET_BACKUP_ROOT):
                legacy_dir = root / legacy_dir_name
                target_dir = root / canonical_dir_name
                if not legacy_dir.is_dir():
                    continue
                if target_dir.exists():

                    for path in legacy_dir.rglob("*"):
                        if not path.is_file():
                            continue
                        destination = target_dir / path.relative_to(legacy_dir)
                        if destination.exists():
                            continue
                        destination.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(path, destination)
                        moved += 1
                else:
                    target_dir.parent.mkdir(parents=True, exist_ok=True)
                    shutil.move(str(legacy_dir), str(target_dir))
                    moved += 1
    return moved


def merge_duplicate_tasks() -> int:
    def merge(tasks):
        groups: dict[tuple[str, str, str], list[tuple[str, dict[str, Any]]]] = {}
        for key, task in tasks.items():
            identity = task_unique_key(task)
            if identity is not None:
                groups.setdefault(identity, []).append((key, task))
        removed = 0
        for items in groups.values():
            items.sort(key=lambda pair: (
                pair[1].get("status") == "running",
                bounded_config_int(pair[1].get("updatedAt", 0), 0, 0),
                bounded_config_int(pair[1].get("createdAt", 0), 0, 0), pair[0],
            ), reverse=True)
            for duplicate_id, duplicate in items[1:]:
                if duplicate.get("status") != "running":
                    tasks.pop(duplicate_id)
                    removed += 1
        return removed
    removed = runtime.get_state_store().mutate_namespace("tasks", merge)
    if removed:
        audit_event("tasks_merged", metadata={"removedCount": removed, "source": "dedupe"})
    return removed


def task_unique_key(task: dict[str, Any]) -> tuple[str, str, str] | None:

    task_type = str(task.get("taskType", "")).strip()
    credential_id = task_credential_id(task)
    owner = str(task.get("owner", "")).strip()
    if not owner or not credential_id or not task_type or task_type == "http":
        return None
    return owner, credential_id, task_type


def find_duplicate_task(tasks: dict[str, dict[str, Any]], task: dict[str, Any], exclude_id: str = "") -> tuple[str, dict[str, Any]] | None:
    key = task_unique_key(task)
    if not key:
        return None
    candidates = [(task_id, item) for task_id, item in tasks.items() if task_id != exclude_id and task_unique_key(item) == key]
    if not candidates:
        return None
    return max(candidates, key=lambda pair: (bounded_config_int(pair[1].get("updatedAt", 0), 0, 0), bounded_config_int(pair[1].get("createdAt", 0), 0, 0), pair[0]))


def merge_duplicate_credentials() -> int:
    def merge(values):
        credentials = values["credentials"]
        groups: dict[tuple[str, str], list[tuple[str, dict[str, Any]]]] = {}
        for key, item in credentials.items():
            owner, account_id = str(item.get("owner", "")), str(item.get("accountId", ""))
            if item.get("type", "reamicro") == "reamicro" and owner and account_id:
                groups.setdefault((owner, account_id), []).append((key, item))
        removed: dict[str, str] = {}
        for items in groups.values():
            items.sort(key=lambda pair: (bounded_config_int(pair[1].get("updatedAt", 0), 0, 0), pair[0]), reverse=True)
            for duplicate_id, _ in items[1:]:
                credentials.pop(duplicate_id)
                removed[duplicate_id] = items[0][0]
        for task in values["tasks"].values():
            old_id = str(task.get("credentialId", ""))
            if old_id in removed:
                task["credentialId"] = removed[old_id]
            if task.get("requestEncrypted"):
                try:
                    request_value = decrypt_secret(str(task["requestEncrypted"]))
                except Exception:
                    if old_id in removed:
                        task.update(enabled=False, status="paused", nextRunAt=0,
                                    lastMessage="任务配置无法解密，请重新配置后恢复")
                    continue
                if isinstance(request_value, dict) and str(request_value.get("credentialId", "")) in removed:
                    new_id = removed[str(request_value["credentialId"])]
                    request_value["credentialId"] = new_id
                    task["credentialId"] = new_id
                    task["requestEncrypted"] = encrypt_secret(request_value)
        return len(removed)
    count = runtime.get_state_store().mutate_namespaces(("credentials", "tasks"), merge)
    if count:
        audit_event("credentials_merged", metadata={"removedCount": count, "source": "admin_read"})
    return count


def enqueue_task_notification(task: dict[str, Any], result: str, message: str, finished_at: int) -> str:
    notification_id = "msg_" + secrets.token_hex(10)
    items = load_notifications()
    compact_message = " ".join(str(message).split())
    if task.get("taskType") == "yeshe_checkin" and result == "success" and compact_message.startswith(("奖励领取失败", "今日奖励领取失败")):
        # The scheduler successfully scheduled its retry, but the user did not receive a reward.
        result = "failed"
    if len(compact_message) > 220:
        compact_message = compact_message[:217].rstrip() + "..."
    notification = {
        "id": notification_id,
        "owner": str(task.get("owner", "")),
        "taskId": str(task.get("id", "")),
        "taskType": str(task.get("taskType", "")),
        "result": result,
        "title": _task_title_label(task.get("taskType", "")) + ("" if result == "success" else "异常"),
        "message": compact_message,
        "createdAt": finished_at,
        "deliveredAt": 0,
    }
    result_items = task.get("notificationItems")
    if isinstance(result_items, list) and result_items and (task.get("taskType") != "yeshe_checkin" or result == "success"):
        notification["items"] = [dict(item) for item in result_items if isinstance(item, dict)]
    if task.get("taskType") == "traveling_merchant" and result == "success":
        transport = task.get("notificationMerchantTransportType")
        if transport in ("HORSE", "SHIP", "NONE"):
            notification["merchantTransportType"] = transport
    items[notification_id] = notification

    owned = sorted((item for item in items.values() if item.get("owner") == task.get("owner")), key=lambda item: int(item.get("createdAt", 0)), reverse=True)
    for expired in owned[200:]:
        items.pop(str(expired.get("id", "")), None)
    save_notifications(items)
    return notification_id


def credential_public(value: dict[str, Any]) -> dict[str, Any]:
    enabled = bool(value.get("enabled", True))
    verify_failures = max(int(value.get("verifyFailures", 0)), 0)
    if not enabled:
        health = "paused"
    elif verify_failures >= 3:
        health = "invalid"
    elif verify_failures:
        health = "warning"
    elif value.get("lastVerifiedAt"):
        health = "valid"
    else:
        health = "unverified"
    return {
        "id": value.get("id", ""),
        "type": value.get("type", "reamicro"),
        "label": value.get("label", "阅微账号"),
        "accountId": value.get("accountId", ""),
        "createdAt": value.get("createdAt", 0),
        "updatedAt": value.get("updatedAt", 0),
        "lastVerifiedAt": value.get("lastVerifiedAt", 0),
        "lastVerifyMessage": value.get("lastVerifyMessage", ""),
        "lastUsedAt": value.get("lastUsedAt", 0),
        "lastFailedAt": value.get("lastFailedAt", 0),
        "verifyFailures": verify_failures,
        "enabled": enabled,
        "health": health,
    }


def backup_owner_dir_name(identity: str) -> str:
    return hashlib.sha256(identity.encode("utf-8")).hexdigest()[:32]


def task_credential_id(task: dict[str, Any]) -> str:
    if task.get("credentialId"):
        return str(task.get("credentialId"))
    if not task.get("requestEncrypted"):
        return ""
    try:
        request = decrypt_secret(str(task["requestEncrypted"]))
        return str(request.get("credentialId", "")) if isinstance(request, dict) else ""
    except Exception:
        return ""


def _task_title_label(task_type: Any) -> str:

    from app.labels import _admin_task_label

    return _admin_task_label(task_type)
