import asyncio
import json
import re
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable
from datetime import datetime, timedelta, timezone
from typing import Any

from app import runtime
from app.config_store import bounded_config_int, merchant_transport_preference
from app.crypto import decrypt_secret
from app.state import load_credentials, load_tasks, task_credential_id


def redact_message(value: str) -> str:
    value = re.sub(r"(?i)\bBearer\s+[^\s\"',;<>]+", "Bearer ***", str(value))
    value = re.sub(
        r"""(?i)(["']?(?:access[_-]?token|refresh[_-]?token|token|password|secret)["']?\s*[:=]\s*)"""
        r"""(["']?)[^\s,;&}\]"']+\2""",
        r"\1***", value,
    )
    return value[:500]


def json_http_request(url: str, token: str, payload: Any, endpoint: str = "", timeout: int = 45) -> tuple[int, Any, str]:
    target = url.rstrip("/") + "/" + endpoint.lstrip("/")
    body = json.dumps(payload if payload is not None else {}, ensure_ascii=False).encode("utf-8")
    request_obj = urllib.request.Request(target, data=body, method="POST", headers={
        "Authorization": f"Bearer {token}",
        "Content-Type": "application/json",
        "Accept": "application/json",
        "platform": "android",
        "User-Agent": "ReaMicro-Cloud-Worker/1.0",
    })
    try:
        with urllib.request.urlopen(request_obj, timeout=timeout) as stream:
            raw = stream.read(128_000).decode("utf-8", errors="replace")
            try:
                parsed = json.loads(raw)
            except ValueError:
                parsed = {"raw": raw}
            return stream.status, parsed, raw
    except urllib.error.HTTPError as error:
        raw = error.read(16_000).decode("utf-8", errors="replace")
        return error.code, {}, raw


def nested_value(value: Any, *keys: str) -> Any:
    current = value
    for key in keys:
        if isinstance(current, dict):
            current = current.get(key)
        else:
            return None
    return current


def reamicro_business_error(body: Any) -> str:

    if not isinstance(body, dict) or "code" not in body:
        return ""
    raw_code = body.get("code")
    try:
        code = int(str(raw_code).strip())
    except (TypeError, ValueError):
        return f"阅微返回无法识别的业务码：{redact_message(str(raw_code))}"
    if code in (0, 200):
        return ""
    message = body.get("message") or body.get("msg") or "未提供错误说明"
    return f"阅微业务码 {code}：{redact_message(str(message))}"


def reamicro_operation_error(body: Any) -> str:
    error = reamicro_business_error(body)
    if error:
        return error
    data = nested_value(body, "data") or body
    if isinstance(data, dict) and data.get("success") is False:
        return str(data.get("message") or data.get("msg") or "服务端未接受操作")
    return ""


LOTTERY_QUALITY_PRIORITY = {
    "LIMIT": 60, "GOLD": 50, "RED": 40, "BLUE": 30, "GREEN": 20, "GREY": 10,
}

LOTTERY_QUALITY_ALIASES = {
    # Read old records, emit the host's six quality codes. Other color codes remain unknown.
    "彩": "LIMIT", "彩色": "LIMIT", "限定": "LIMIT", "GRAY": "GREY",
    "红": "RED",
    "红色": "RED",
    "绝品": "RED",
    "传说": "RED",
    "橙": "ORANGE",
    "橙色": "ORANGE",
    "金": "GOLD",
    "金色": "GOLD",
    "紫": "PURPLE",
    "紫色": "PURPLE",
    "珍品": "PURPLE",
    "蓝": "BLUE",
    "蓝色": "BLUE",
    "精品": "BLUE",
    "绿": "GREEN",
    "绿色": "GREEN",
    "良品": "GREEN",
    "灰": "GREY",
    "灰色": "GREY",
    "普通": "GREY",
}


def normalize_lottery_quality(value: Any) -> str:
    quality = str(value or "").strip().upper()
    return LOTTERY_QUALITY_ALIASES.get(quality, quality)


def lottery_result_items(body: Any) -> list[dict[str, Any]]:

    result = (
        nested_value(body, "data", "props")
        or nested_value(body, "props")
        or nested_value(body, "data", "result")
        or nested_value(body, "result")
        or nested_value(body, "data")
    )
    if isinstance(result, str):
        text = result.strip()
        if text.startswith(("{", "[")):
            try:
                result = json.loads(text)
            except ValueError:
                return []
        else:
            return []
    items = result if isinstance(result, list) else [result] if isinstance(result, dict) else []
    parsed: list[dict[str, Any]] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        name = item.get("name") or item.get("cardName") or item.get("propName") or item.get("title")
        quality = item.get("quality") or item.get("cardQuality") or item.get("propQuality") or item.get("rarity")
        if isinstance(name, str) and name.strip():
            count = bounded_config_int(item.get("count") or item.get("quantity") or item.get("num") or 1, 1, 1)
            parsed.append({
                "name": str(name).strip(),
                "quality": normalize_lottery_quality(quality),
                "count": count,
            })
    return parsed


def aggregate_lottery_items(items: list[dict[str, Any]]) -> list[dict[str, Any]]:

    merged: dict[tuple[str, str], int] = {}
    for item in items:
        name = str(item.get("name", "")).strip()
        if not name:
            continue
        quality = normalize_lottery_quality(item.get("quality", ""))
        count = bounded_config_int(item.get("count", 1), 1, 1)
        merged[(name, quality)] = merged.get((name, quality), 0) + count
    result = [
        {"name": name, "quality": quality, "count": count}
        for (name, quality), count in merged.items()
    ]
    result.sort(key=lambda item: (
        -LOTTERY_QUALITY_PRIORITY.get(str(item.get("quality", "")), 0),
        str(item.get("name", "")).casefold(),
    ))
    return result


def lottery_items_summary(items: list[dict[str, Any]]) -> str:

    return "、".join(f"{item['name']} x{item['count']}" for item in aggregate_lottery_items(items))


def lottery_result_summaries(body: Any) -> list[str]:

    return [f"{item['name']} x{item['count']}" for item in aggregate_lottery_items(lottery_result_items(body))]


def lottery_result_summary(body: Any) -> str:

    return lottery_items_summary(lottery_result_items(body))


def credential_for_task(task: dict[str, Any]) -> tuple[dict[str, Any], dict[str, Any]]:
    request = decrypt_secret(str(task.get("requestEncrypted", ""))) if task.get("requestEncrypted") else {}
    credential_id = str(request.get("credentialId", "")).strip()
    credentials = load_credentials()
    credential = credentials.get(credential_id)
    if not credential or credential.get("owner") != task.get("owner"):
        raise ValueError("阅微凭据不存在或不属于当前账号")
    if not credential.get("enabled", True):
        raise ValueError("阅微凭据已暂停，请重新验证后再运行任务")
    secret_encrypted = str(credential.get("secretEncrypted", ""))
    credential_owner = str(credential.get("owner", ""))
    try:
        secret = decrypt_secret(secret_encrypted)
    except Exception as error:
        update_credential_health(
            str(credential.get("id", credential_id)), False, f"凭据解密失败：{error}",
            expected_owner=credential_owner, expected_secret_encrypted=secret_encrypted,
        )
        raise ValueError("阅微凭据无法解密，请重新上传")
    if not isinstance(secret, dict) or not secret.get("token"):
        raise ValueError("阅微凭据无有效 token")
    update_credential_health(
        str(credential.get("id", credential_id)), True, "任务使用成功", used=True,
        expected_owner=credential_owner, expected_secret_encrypted=secret_encrypted,
    )
    return request, secret


def claim_daily_lore_reward(base_url: str, token: str, request: dict[str, Any], user_lore_id: int,
                            lore: dict[str, Any]) -> tuple[str, str]:

    endpoint = str(request.get("completeEndpoint") or "rest/community/complete-daily-lore")
    status_code, body, _ = json_http_request(base_url, token, {"userLoreId": user_lore_id}, endpoint)
    message = nested_value(body, "data", "message") or nested_value(body, "message") or nested_value(body, "msg") or ""
    try:
        data = automation_data(status_code, body, allow_unit=True)
    except AutomationRejected as error:
        if claim_reward_already_granted(message):
            return "already", "轶闻奖励此前已领取"
        if reward_not_ready(message):
            return "locked", "轶闻奖励尚未解锁，5 分钟后再次检查"
        return "failed", str(error)
    except AutomationReplyError as error:
        return "failed", str(error)
    if "claimed" in data and data["claimed"] is not True:
        if reward_not_ready(message):
            return "locked", "轶闻奖励尚未解锁，5 分钟后再次检查"
        return "failed", "服务端尚未确认奖励已领取"
    # 2.3.6 CompleteDailyLoreRes can replace the coin count from GetDailyLoreRes.
    if data.get("coin") is not None:
        lore["coin"] = data["coin"]
    return "granted", "轶闻奖励领取成功"


def claim_reward_already_granted(message: Any) -> bool:

    text = str(message or "")
    if any(pattern in text for pattern in CLAIM_ALREADY_GRANTED_PATTERNS):
        return True
    if any(pattern in text.lower() for pattern in ("already claimed", "already received")):
        return True
    return False


def reward_not_ready(message: Any) -> bool:
    text = str(message or "")
    return any(pattern in text for pattern in REWARD_NOT_READY_PATTERNS)


CLAIM_ALREADY_GRANTED_PATTERNS = (
    "已领取",
    "已经领取",
    "已领过",
    "重复领取",
    "已发放",
    "已到账",
    "already claimed",
    "already received",
)


REWARD_NOT_READY_PATTERNS = (
    "未达到领取条件",
    "尚未解锁",
    "暂未解锁",
    "未到领取时间",
    "暂不可领取",
    "尚不可领取",
)


LOTTERY_BALANCE_EXHAUSTED_PATTERNS = (
    "彩筹不足",
    "彩筹不够",
    "没有足够彩筹",
    "余额不足",
    "insufficient balance",
)


def lottery_balance_exhausted(*values: Any) -> bool:

    text = " ".join(
        json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else str(value or "")
        for value in values
    ).lower()
    return any(pattern in text for pattern in LOTTERY_BALANCE_EXHAUSTED_PATTERNS)


def timestamp_millis(value: Any) -> int:

    try:
        timestamp = int(value or 0)
    except (TypeError, ValueError):
        return 0
    if timestamp <= 0:
        return 0
    return timestamp * 1000 if timestamp < 100_000_000_000 else timestamp


def daily_lore_reward_items(lore: Any) -> list[dict[str, Any]]:

    rewards: list[dict[str, Any]] = []
    data = lore.get("data", lore) if isinstance(lore, dict) else {}
    if not isinstance(data, dict):
        return rewards
    exp = bounded_config_int(data["yueli"] if data.get("yueli") is not None else data.get("exp"), 0, 0)
    gem = bounded_config_int(data.get("gem"), 0, 0)
    coin = bounded_config_int(data.get("coin"), 0, 0)
    if exp > 0:
        rewards.append({"name": "阅历", "quality": "", "count": exp})
    if gem > 0:
        rewards.append({"name": "彩筹", "quality": "", "count": gem})
    if coin > 0:
        rewards.append({"name": "铜钱", "quality": "", "count": coin})
    prop_name = str(data.get("propName") or "").strip()
    prop_quality = str(data.get("propQuality") or "").strip()
    if prop_name:
        rewards.append({"name": prop_name, "quality": normalize_lottery_quality(prop_quality), "count": 1})
    return rewards


def daily_lore_reward_summary(lore: Any) -> str:

    return lottery_items_summary(daily_lore_reward_items(lore))


def execute_http_task(task: dict[str, Any]) -> tuple[str, str]:
    request = decrypt_secret(str(task.get("requestEncrypted", ""))) if task.get("requestEncrypted") else {}
    url = str(request.get("url", "")).strip()
    if not url.startswith(("https://", "http://")):
        return "failed", "任务 URL 无效"
    method = str(request.get("method", "GET")).upper()
    body = request.get("body", "")
    if isinstance(body, str):
        body_bytes = body.encode("utf-8")
    else:
        body_bytes = json.dumps(body, ensure_ascii=False).encode("utf-8")
    request_obj = urllib.request.Request(url, data=body_bytes if method != "GET" else None, method=method)
    for key, value in dict(request.get("headers", {})).items():
        request_obj.add_header(str(key), str(value))
    try:
        with urllib.request.urlopen(request_obj, timeout=30) as stream:
            response_body = stream.read(4_096).decode("utf-8", errors="replace")
            if any(word in response_body.lower() for word in ("captcha", "验证码", "risk-control", "风控")):
                return "paused", "检测到验证码或风控响应，任务已暂停"
            return "success", f"HTTP {stream.status}: {response_body[:300]}"
    except urllib.error.HTTPError as error:
        body_text = error.read(2_000).decode("utf-8", errors="replace")
        if error.code in (401, 403, 429) or any(word in body_text.lower() for word in ("captcha", "验证码", "风控")):
            return "paused", f"HTTP {error.code} 触发认证/风控，任务已暂停"
        return "failed", f"HTTP {error.code}: {body_text[:300]}"
    except Exception as error:
        return "failed", str(error)


def execute_reamicro_task(task: dict[str, Any]) -> tuple[str, str]:
    if task.get("taskType") == "pawn":
        return execute_pawn_task(task)
    if task.get("taskType") == "traveling_merchant":
        return execute_traveling_merchant_task(task)
    result, message = _execute_reamicro_task_body(task)
    if task.get("taskType") == "yeshe_draw_card" and result == "success":
        task["triggeredByCheckinReward"] = False
    return result, message


def blessing_label(blessing_type: Any) -> str:
    return {"LUCK": "求运", "SAFETY": "求安", "WEALTH": "求财"}.get(str(blessing_type or "").strip().upper(), "")


def blessing_note(details: dict[str, Any]) -> str:
    if details.get("skipped"):
        return f" · {details['skipped']}"
    label = blessing_label(details.get("activeType"))
    if not label:
        return ""
    if not details.get("prayed"):
        return f" · 沿用祈禳：{label}"
    return f" · 已祈禳：{label}"


class AutomationPaused(Exception):
    pass


class AutomationReplyError(ValueError):
    pass


class AutomationRejected(AutomationReplyError):
    pass


def automation_post(base_url: str, token: str, payload: Any, endpoint: str) -> dict[str, Any]:
    try:
        status, body, _ = json_http_request(base_url, token, payload, endpoint)
    except (OSError, ValueError) as error:
        raise AutomationReplyError(redact_message(str(error))) from error
    return automation_data(status, body)


def automation_data(status: int, body: Any, *, allow_unit: bool = False) -> dict[str, Any]:
    code = body.get("code") if isinstance(body, dict) else None
    if status in (401, 403, 429) or (200 <= status < 300 and type(code) is int and code in (401, 403, 429)):
        raise AutomationPaused(f"阅微认证或限流 {status if status in (401, 403, 429) else code}，本次任务已停止")
    if not 200 <= status < 300:
        raise AutomationReplyError(f"HTTP {status}")
    if type(code) is not int or code not in (0, 200):
        error_type = AutomationRejected if type(code) is int and code not in range(500, 600) else AutomationReplyError
        raise error_type(reamicro_business_error(body) or "响应状态码无效")
    data = body.get("data")
    if allow_unit and data is None:
        data = body
    if not isinstance(data, dict) or ("success" in body and body["success"] is not True):
        raise AutomationReplyError("响应内容无效")
    if "success" in data and data["success"] is not True:
        if data["success"] is False:
            raise AutomationRejected(str(data.get("message") or "服务端未接受操作"))
        raise AutomationReplyError("响应成功状态无效")
    return data


def merchant_lore_generated_today(task: dict[str, Any]) -> bool:
    owner = task.get("owner")
    credential = task_credential_id(task)
    if not owner or not credential:
        return False
    today = datetime.now(timezone(timedelta(hours=8))).date().isoformat()
    for lore in load_tasks().values():
        if (lore.get("taskType") == "yeshe_checkin" and lore.get("owner") == owner
                and task_credential_id(lore) == credential and lore.get("lastCheckinDate") == today
                and 0 < _safe_long(str(lore.get("claimLoreId"))) <= 2**63 - 1):
            return True
    return False


def ensure_taoist_blessing(
    base_url: str, token: str, request: dict[str, Any], blessing_type: Any,
    accepted: set[str], details: dict[str, Any], before_prayer: Callable[[], None], attempted: bool = False,
    merchant: dict[str, Any] | None = None,
) -> str | None:
    requested = str(blessing_type or "").strip().upper()
    if not requested:
        return None
    if requested not in accepted:
        return f"不支持的运签配置：{requested}"
    endpoint = str(request.get("blessingEndpoint") or "rest/community/get-taoist-blessing")
    try:
        data = automation_post(base_url, token, {}, endpoint)
        blessing = data.get("blessing")
        if "blessing" not in data and merchant is None:
            return "服务端未明确返回当前签况"
        if merchant is not None:
            count = data.get("todayPrayCount", 0)
            if type(count) is not int or count < 0 or not isinstance(data.get("freePrayAvailable", False), bool):
                return "查询运签响应无效"
        if blessing is not None:
            active = blessing.get("blessingType") if isinstance(blessing, dict) else None
            if not isinstance(active, str) or not active.strip():
                return "查询运签响应无效"
            active = active.strip().upper()
            if active in accepted:
                details.update(activeType=active, prayed=False)
                return None
            if active != "LUCK" or merchant is None:
                return "保留其他用途的运签，不替换"
            if not merchant_lore_generated_today(merchant):
                return "已有求运，保留供轶闻使用，不替换"
        if attempted:
            return "本次出发已处理过运签，不重复祈禳"
        if requested == "LUCK":
            prayer_count = data.get("todayPrayCount", 0)
            if type(prayer_count) is not int or prayer_count < 0:
                return "今日祈禳次数无效"
            if prayer_count:
                return "今日已有祈禳记录，本次不求运"
        before_prayer()
        result = automation_post(base_url, token, {"blessingType": requested},
                                 str(request.get("prayEndpoint") or "rest/community/pray-taoist-blessing"))
        if result.get("success") is not True:
            return "服务端未确认本次祈禳成功"
        prayed = result.get("blessing")
        if prayed is None:
            prayed = automation_post(base_url, token, {}, endpoint).get("blessing")
        if not isinstance(prayed, dict) or str(prayed.get("blessingType") or "").strip().upper() != requested:
            return "服务端未确认配置的签种生效"
    except AutomationReplyError as error:
        return str(error)
    details.update(activeType=requested, prayed=True)
    return None


def checkpoint_automation(task: dict[str, Any], **changes: Any) -> None:
    runtime.get_state_store().update_running_task(task, changes)
    task.update(changes)


def checkpoint_lore_attempt(task: dict[str, Any], today: str) -> None:
    if datetime.now(timezone(timedelta(hours=8))).date().isoformat() != today:
        raise ValueError("已跨北京时间日期，未提交旧日期的轶闻或祈禳请求")
    checkpoint_automation(task, lorePrayerAttemptDate=today)


def _execute_reamicro_task_body(task: dict[str, Any]) -> tuple[str, str]:
    request, secret = credential_for_task(task)
    base_url = str(secret.get("baseUrl") or "https://api.reamicro.zhendong.ltd/").strip()
    token = str(secret.get("token"))
    task_type = str(task.get("taskType"))
    task.pop("notificationItems", None)
    configured_body = request.get("body", {})
    if isinstance(configured_body, str):
        try:
            configured_body = json.loads(configured_body or "{}")
        except ValueError:
            configured_body = {}
    if task_type == "yeshe_draw_card":
        if not task.get("triggeredByCheckinReward", False):
            task["waitingForCheckinReward"] = True
            return "success", "等待轶闻奖励领取后触发"
        daily_limit = min(bounded_config_int(request.get("dailyLimit", 3), 3, 0), 20)
        today = datetime.now(timezone(timedelta(hours=8))).date().isoformat()
        used_today = bounded_config_int(task.get("dailyCounter", 0), 0, 0) if task.get("dailyCounterDate") == today else 0
        if daily_limit > 0 and used_today >= daily_limit:
            return "success", f"今日已达到 {daily_limit} 抽上限"
        if daily_limit == 0:
            status_code, user_info, raw = json_http_request(
                base_url,
                token,
                {},
                str(request.get("userInfoEndpoint") or "rest/user/get-user-info"),
            )
            if status_code in (401, 403, 429):
                return "paused", f"读取彩筹余额时触发阅微认证/风控响应 HTTP {status_code}"
            if status_code < 200 or status_code >= 300:
                return "failed", f"读取彩筹余额失败 HTTP {status_code}: {redact_message(raw)}"
            business_error = reamicro_business_error(user_info)
            if business_error:
                return "failed", f"读取彩筹余额失败：{business_error}"
            gem_value = nested_value(user_info, "data", "gem")
            if gem_value is None:
                return "failed", "阅微用户信息响应缺少彩筹余额 gem"
            try:
                if not re.fullmatch(r"[0-9]+", str(gem_value).strip()):
                    raise ValueError
                draw_target = int(gem_value)
            except (ValueError, TypeError, OverflowError):
                return "failed", "读取彩筹余额失败：响应未返回有效余额"
        else:
            draw_target = daily_limit - used_today
        configured_endpoint = str(request.get("endpoint") or "").strip()
        endpoint = configured_endpoint if configured_endpoint and "lottery" not in configured_endpoint else "rest/community/wish"
        draw_items: list[dict[str, Any]] = []
        consumed = 0
        insufficient = False

        def completed_draw_detail() -> str:
            return lottery_items_summary(draw_items)

        def partial_receipt() -> str:
            if consumed == 0:
                return ""
            summary = completed_draw_detail()
            return f"；本次已祈愿 {consumed} 次，" + (f"获得 {summary}" if summary else "未返回奖励明细")

        def remember_draw_result() -> None:
            aggregated = aggregate_lottery_items(draw_items)
            task["lastDrawItems"] = aggregated
            task["notificationItems"] = aggregated
            task["lastDrawResult"] = lottery_items_summary(aggregated)
            task["lastDrawAt"] = int(datetime.now(timezone.utc).timestamp() * 1000)

        while consumed < draw_target:
            request_count = 9 if draw_target - consumed >= 9 else 1
            wish_body = dict(configured_body) if isinstance(configured_body, dict) else {}
            wish_body["count"] = request_count
            status_code, body, raw = json_http_request(base_url, token, wish_body, endpoint)
            if status_code in (401, 403, 429):
                return "paused", f"阅微认证/风控响应 HTTP {status_code}{partial_receipt()}"
            business_error = reamicro_business_error(body) if 200 <= status_code < 300 else ""
            if lottery_balance_exhausted(body, raw, business_error):
                insufficient = True
                break
            if status_code < 200 or status_code >= 300:
                return "failed", f"祈愿请求 HTTP {status_code}: {redact_message(raw)}{partial_receipt()}"
            if business_error:
                return "failed", f"祈愿失败：{business_error}{partial_receipt()}"
            wish_success = nested_value(body, "data", "success")
            if wish_success is False:
                message = nested_value(body, "data", "message") or "阅微未返回失败原因"
                return "failed", f"祈愿失败：{redact_message(str(message))}{partial_receipt()}"
            draw_items.extend(lottery_result_items(body))
            consumed += request_count
            task["dailyCounterDate"] = today
            task["dailyCounter"] = used_today + consumed
            remember_draw_result()
        task["waitingForCheckinReward"] = False
        if insufficient:
            return "success", "彩筹不足以完成本次祈愿" + partial_receipt()
        if consumed == 0:
            return "success", "彩筹余额为 0"
        detail = completed_draw_detail()
        remember_draw_result()
        return "success", detail or f"本次已祈愿 {consumed} 次，未返回奖励明细"
    if task_type == "yeshe_checkin":
        china_zone = timezone(timedelta(hours=8))
        now_ms = int(datetime.now(timezone.utc).timestamp() * 1000)
        today = datetime.fromtimestamp(now_ms / 1000, china_zone).date().isoformat()
        previous_id = _safe_long(task.get("claimLoreId"))
        last_date = str(task.get("lastCheckinDate") or "")
        completed_date = str(task.get("claimCompletedDate") or "")
        yesterday = (datetime.fromtimestamp(now_ms / 1000, china_zone).date() - timedelta(days=1)).isoformat()
        new_day = (previous_id > 0 and last_date == yesterday and completed_date == last_date
                   and str(task.get("lorePrayerAttemptDate") or "") <= last_date)
        task.pop("claimJustCompleted", None)
        task.pop("nextRunAtOverride", None)
        blessing_details: dict[str, Any] = {}
        def checkpoint() -> None:
            checkpoint_lore_attempt(task, today)

        if new_day:
            failure = ensure_taoist_blessing(base_url, token, request, request.get("blessingType"), {"LUCK"},
                                            blessing_details, checkpoint)
            if failure:
                blessing_details["skipped"] = f"{failure}，本次跳过祈禳"
        elif request.get("blessingType") and last_date != today:
            blessing_details["skipped"] = "先同步轶闻状态，本次不求运"
        suffix = blessing_note(blessing_details)
        checkpoint()
        status_code, lore, raw = json_http_request(base_url, token, configured_body, str(request.get("endpoint") or "rest/community/get-daily-lore"))
        try:
            data = automation_data(status_code, lore)
        except AutomationReplyError as error:
            return "failed", f"获取每日轶闻失败：{error}"
        lore_id = _safe_long(str(data.get("id")))
        if not 0 < lore_id <= 2**63 - 1:
            return "failed", "阅微每日轶闻响应缺少 userLoreId"
        if not isinstance(data.get("claimed"), bool) or ("isFinish" in data and not isinstance(data["isFinish"], bool)):
            return "failed", "阅微每日轶闻领取状态无效"
        same_lore = previous_id == lore_id
        started = timestamp_millis(data.get("startTime"))
        lore_date = (datetime.fromtimestamp(started / 1000, china_zone).date().isoformat() if started
                     else (last_date if same_lore and last_date else today))
        task["lastCheckinDate"] = lore_date
        if same_lore and completed_date:
            if lore_date != today:
                task["nextRunAtOverride"] = now_ms + 3_600_000
            return "success", "该轶闻奖励已领取"
        if not same_lore:
            task["claimRetryCount"] = 0
            task["claimFinalAttemptDate"] = ""
            task["claimCompletedDate"] = ""
        task["lastCheckinAt"] = task.get("lastCheckinAt", now_ms) if same_lore else now_ms
        task["claimLoreId"] = lore_id
        end_time = timestamp_millis(data.get("endTime"))
        claim_due_at = end_time or (_safe_long(task.get("claimDueAt")) if same_lore else 0)
        task["claimDueAt"] = claim_due_at
        reward_claimed = bool(data.get("claimed"))
        ready = bool(data.get("isFinish")) if "isFinish" in data else 0 < claim_due_at <= now_ms
        if not reward_claimed and not ready:
            if claim_due_at > now_ms:
                task["nextRunAtOverride"] = claim_due_at
                end_label = datetime.fromtimestamp(claim_due_at / 1000, china_zone).strftime("%m-%d %H:%M")
                return "success", f"轶闻奖励 {end_label} 解锁{suffix}"
            task["nextRunAtOverride"] = now_ms + (5 * 60_000 if claim_due_at else 3_600_000)
            return "success", f"轶闻奖励待领取，已安排后续查询{suffix}"
        if reward_claimed:
            claim_result, claim_message = "already", "轶闻奖励此前已领取"
        else:
            if datetime.now(china_zone).date().isoformat() != today:
                task["nextRunAtOverride"] = now_ms + 60_000
                return "success", "已跨北京时间日期，重新确认轶闻后再领奖"
            checkpoint()
            claim_result, claim_message = claim_daily_lore_reward(base_url, token, request, lore_id, data)
        if claim_result == "paused":
            return "paused", claim_message
        if claim_result in {"granted", "already", "locked"}:
            task["claimRetryCount"] = 0
            task["claimFinalAttemptDate"] = ""
            if claim_result == "locked":
                task["nextRunAtOverride"] = now_ms + 5 * 60_000
                return "success", "奖励尚未解锁，5 分钟后再次检查"
            finished = datetime.now(china_zone)
            task["lastClaimAt"] = timestamp_millis(data.get("completeTime")) or int(finished.timestamp() * 1000)
            task["claimCompletedDate"] = datetime.fromtimestamp(task["lastClaimAt"] / 1000, china_zone).date().isoformat()
            task["claimJustCompleted"] = task["claimCompletedDate"] == finished.date().isoformat()
            if lore_date != finished.date().isoformat():
                task["nextRunAtOverride"] = int(finished.timestamp() * 1000) + 3_600_000
            reward_items = daily_lore_reward_items(data)
            reward_summary = lottery_items_summary(reward_items)
            task["notificationItems"] = reward_items
            detail = f"：{reward_summary}" if reward_summary else ""
            return "success", f"奖励已领取{detail}{suffix}"
        retry_count = bounded_config_int(task.get("claimRetryCount", 0), 0, 0) + 1
        task["claimRetryCount"] = retry_count
        local_now = datetime.fromtimestamp(now_ms / 1000, china_zone)
        if retry_count <= 3:
            task["nextRunAtOverride"] = now_ms + 5 * 60_000
            return "success", f"奖励领取失败，5 分钟后重试：{redact_message(str(claim_message))}"
        if task.get("claimFinalAttemptDate") != today:
            final_at = local_now.replace(hour=23, minute=59, second=0, microsecond=0)
            if final_at <= local_now:
                final_at = local_now + timedelta(minutes=1)
            task["claimFinalAttemptDate"] = today
            task["nextRunAtOverride"] = int(final_at.timestamp() * 1000)
            return "success", f"奖励领取失败，23:59 最后重试：{redact_message(str(claim_message))}"
        task["claimFinalFailedDate"] = today
        return "success", f"今日奖励领取失败：{redact_message(str(claim_message))}"
    if task_type == "cloud_auto_read":
        books = request.get("books") if isinstance(request.get("books"), list) else []
        uses_recent_books = not books
        if not books:
            recent_endpoint = str(request.get("recentEndpoint") or "rest/reader/get-read-record-list")
            status_code, record_body, raw = json_http_request(
                base_url,
                token,
                {"pageNum": 1, "pageSize": int(request.get("recentLimit", 1) or 1)},
                recent_endpoint,
            )
            if status_code < 200 or status_code >= 300:
                return ("paused", f"读取最近阅读记录失败 HTTP {status_code}") if status_code in (401, 403, 429) else ("failed", f"读取最近阅读记录失败 HTTP {status_code}: {redact_message(raw)}")
            business_error = reamicro_business_error(record_body)
            if business_error:
                return "failed", f"读取最近阅读记录失败：{business_error}"
            books = nested_value(record_body, "data", "list") or nested_value(record_body, "data") or []
        if isinstance(books, dict):
            books = [books]
        if not isinstance(books, list):
            books = []
        books = books[: max(1, min(int(request.get("bookLimit", 1) or 1), 10))]
        duration_minutes = max(1, min(int(request.get("durationMinutes", 30) or 30), 720))
        daily_limit_minutes = max(1, min(int(request.get("dailyLimitMinutes", 720) or 720), 1440))
        today = datetime.now(timezone(timedelta(hours=8))).date().isoformat()
        used_today = int(task.get("dailyReadMinutes", 0)) if task.get("dailyReadDate") == today else 0
        duration_minutes = min(duration_minutes, max(daily_limit_minutes - used_today, 0))
        if duration_minutes <= 0:
            return "success", f"今日已达到 {daily_limit_minutes} 分钟上限"
        rotation = int(task.get("bookRotation", 0)) % max(len(books), 1)
        books = books[rotation:] + books[:rotation]
        completed = 0
        completed_minutes = 0
        completed_books: list[str] = []
        for offset, book in enumerate(books):
            current_duration = min(duration_minutes, max(daily_limit_minutes - used_today - completed_minutes, 0))
            if current_duration <= 0:
                break
            if not isinstance(book, dict):
                continue
            raw_book_id = book.get("bookId")
            if not uses_recent_books and raw_book_id in (None, ""):

                raw_book_id = book.get("cloudBookId")
            try:
                book_id = int(str(raw_book_id).strip())
            except (TypeError, ValueError):
                continue
            if book_id <= 0:
                continue
            time_payload = {"list": [{"bookId": book_id, "date": today, "duration": current_duration * 60, "verify": ""}]}
            time_endpoint = str(request.get("timeEndpoint") or "rest/reader/update-read-time-by-date")
            time_status, time_body, time_raw = json_http_request(base_url, token, time_payload, time_endpoint)
            if time_status in (401, 403, 429):
                return "paused", f"上报阅读时长触发认证/风控 HTTP {time_status}"
            if time_status < 200 or time_status >= 300:
                return "failed", f"上报阅读时长失败 HTTP {time_status}: {redact_message(time_raw)}"
            business_error = reamicro_business_error(time_body)
            if business_error:
                return "failed", f"上报阅读时长失败：{business_error}"
            completed += 1
            completed_minutes += current_duration
            task["dailyReadDate"] = today
            task["dailyReadMinutes"] = used_today + completed_minutes
            task["bookRotation"] = rotation + offset + 1
            completed_books.append(str(book.get("name") or book.get("bookName") or f"图书 {book_id}").strip())
        if completed:
            book_summary = "、".join(completed_books)
            return "success", f"{book_summary} · {completed_minutes} 分钟"
        return "failed", "没有找到可阅读的图书"
    return "failed", f"未知阅微任务类型：{task_type}"


PROHIBITED_PAWN_PROP_HINTS = {
    "1": "祈禳消耗物品",
    "2": "祈禳消耗物品",
    "3": "祈禳消耗物品",
    "4": "祈禳消耗物品",
    "10": "祈禳消耗物品",
    "11": "传承消耗物品（清酒）",
    "12": "祈禳消耗物品（剡藤）",
    "13": "传承消耗物品（檀香）",
    "14": "祈禳消耗物品（青瓷）",
    "15": "祈禳消耗物品（徽墨）",
    "16": "备选消耗物品（端砚）",
    "17": "夺宝消耗物品（琬琰）",
    "18": "传承消耗物品（欹器）",


    "name:青圭": "招募消耗物品（青圭）",
}


def execute_pawn_task(task: dict[str, Any]) -> tuple[str, str]:

    request, secret = credential_for_task(task)
    base_url = str(secret.get("baseUrl") or "https://api.reamicro.zhendong.ltd/").strip()
    token = str(secret.get("token"))
    status, body, raw = json_http_request(
        base_url, token, {}, str(request.get("pawnCountEndpoint") or "rest/community/get-pawn-count"),
    )
    if status in (401, 403, 429):
        return "paused", f"获取期物典当信息触发认证/风控 HTTP {status}"
    if status < 200 or status >= 300:
        return "failed", f"获取期物典当信息失败 HTTP {status}: {redact_message(raw)}"
    error = reamicro_business_error(body)
    if error:
        return "failed", f"获取期物典当信息失败：{error}"
    data = nested_value(body, "data") or {}
    remaining = max(bounded_config_int(data.get("remaining", 0), 0, 0), 0)
    max_per_day = max(bounded_config_int(data.get("maxPerDay", 0), 0, 0), 0)
    used_today = max(bounded_config_int(data.get("usedToday", 0), 0, 0), 0)
    prop_id = str(data.get("specialPropId") or "").strip()
    prop_name = str(data.get("specialPropName") or "期物")
    if remaining <= 0:
        return "success", f"今日可典当次数已用完（{used_today}/{max_per_day}）"
    if prop_id in PROHIBITED_PAWN_PROP_HINTS:
        return "success", f"今日期物「{prop_name}」是{PROHIBITED_PAWN_PROP_HINTS[prop_id]}，跳过典当"
    if f"name:{prop_name}" in PROHIBITED_PAWN_PROP_HINTS:
        return "success", f"今日期物「{prop_name}」是{PROHIBITED_PAWN_PROP_HINTS[f'name:{prop_name}']}，跳过典当"

    if str(data.get("specialPropQuality") or "").strip().upper() == "RED":
        return "success", f"今日期物「{prop_name}」是红色品质，不自动典当"
    status, body, raw = json_http_request(
        base_url, token, {}, str(request.get("materialsEndpoint") or "rest/community/get-user-materials"),
    )
    if status in (401, 403, 429):
        return "paused", f"读取背包触发认证/风控 HTTP {status}"
    if status < 200 or status >= 300:
        return "failed", f"读取背包失败 HTTP {status}: {redact_message(raw)}"
    materials = nested_value(body, "data", "materials")
    if not isinstance(materials, list):
        materials = []
    target = next(
        (item for item in materials if isinstance(item, dict) and str(item.get("propId") or "").strip() == prop_id),
        None,
    )
    if target is None:
        return "success", f"背包里没有期物「{prop_name}」，跳过典当"
    quantity = max(bounded_config_int(target.get("quantity", 0), 0, 0), 0)
    if quantity <= 0:
        return "success", f"期物「{prop_name}」持有数量为 0，跳过典当"
    user_prop_id = target.get("userPropId")
    if user_prop_id in (None, ""):
        return "failed", f"期物「{prop_name}」缺少 userPropId，无法典当"
    success_count = 0
    coin = 0
    failure = ""
    for _ in range(min(remaining, quantity)):
        status, body, raw = json_http_request(
            base_url, token, {"userPropId": int(user_prop_id)},
            str(request.get("pawnEndpoint") or "rest/community/pawn"),
        )
        if status in (401, 403, 429):
            failure = f"触发认证/风控 HTTP {status}"
            break
        if status < 200 or status >= 300:
            failure = f"HTTP {status}: {redact_message(raw)}"
            break
        error = reamicro_operation_error(body)
        if error:
            failure = str(error)
            break
        receipt = body.get("data", body) if isinstance(body, dict) else None
        amount = receipt.get("coin") if isinstance(receipt, dict) else None
        if not isinstance(receipt, dict) or receipt.get("success") is not True or type(amount) is not int or not 0 <= amount <= 2**63 - 1:
            failure = "典当回执未确认成功与金额，已停止本轮"
            break
        coin += amount
        success_count += 1
    task["lastPawnDate"] = datetime.now(timezone(timedelta(hours=8))).date().isoformat()
    task["pawnUsedToday"] = used_today + success_count
    task["pawnLastCoin"] = coin
    if success_count == 0:
        return "failed", f"典当失败：{failure or '未知原因'}"
    tail = f"（第 {success_count + 1} 次中断：{failure}）" if failure else ""
    return ("failed" if failure else "success"), f"典当「{prop_name}」{success_count} 件，获得铜钱 {coin} 文{tail}"

def _safe_long(value: Any) -> int:
    try:
        return int(value)
    except (TypeError, ValueError, OverflowError):
        return 0


def merchant_profit_text(event_title: Any, settlement_amount: Any, principal: Any) -> str:

    delta = _safe_long(settlement_amount) - _safe_long(principal)
    profit = f"收益 +{delta}" if delta >= 0 else f"亏损 {delta}"
    title = str(event_title or "").strip() or "行商"
    return f"{title} · {profit}"


def _merchant_rewards(trip: dict[str, Any], catalog: Any) -> list[str]:
    rewards = []
    treasure = trip.get("acquiredTreasure") or trip.get("rewardTreasure")
    vehicle = trip.get("acquiredTransport")
    reward_id = _safe_long(trip.get("rewardTransportId"))
    if isinstance(treasure, dict) and treasure.get("name"):
        rewards.append(f"宝物「{treasure['name']}」")
    elif isinstance(vehicle, dict) or reward_id > 0:
        name = next((item.get("name") for item in catalog if isinstance(item, dict) and _safe_long(item.get("id")) == reward_id),
                    None) if isinstance(catalog, list) else None
        if isinstance(vehicle, dict):
            name = vehicle.get("name")
        rewards.append(f"舆舸「{name}」" if name else "舆舸奖励")
    material = trip.get("acquiredMaterial") or trip.get("rewardMaterial")
    if isinstance(material, dict) and material.get("name") and _safe_long(material.get("quantity")) > 0:
        rewards.append(f"期物「{material['name']}」×{_safe_long(material['quantity'])}")
    return rewards


def _merchant_settlement_text(trip: dict[str, Any], rewards: list[str]) -> str:
    if not rewards or _safe_long(trip.get("settlementAmount")) != _safe_long(trip.get("principal")):
        heading = merchant_profit_text(trip.get("eventTitle"), trip.get("settlementAmount"), trip.get("principal"))
    else:
        heading = str(trip.get("eventTitle") or "行商")
    return f"{heading} · {'、'.join(rewards)}" if rewards else heading


def execute_traveling_merchant_task(task: dict[str, Any]) -> tuple[str, str]:

    task.pop("notificationMerchantTransportType", None)
    request, secret = credential_for_task(task)
    base_url = str(secret.get("baseUrl") or "https://api.reamicro.zhendong.ltd/").strip()
    token = str(secret.get("token"))
    now_ms = int(datetime.now(timezone.utc).timestamp() * 1000)
    task["nextRunAtOverride"] = now_ms + 5 * 60_000
    task.pop("notificationItems", None)
    endpoint = str(request.get("endpoint") or "rest/community/get-traveling-merchant")
    body = automation_post(base_url, token, request.get("body", {}), endpoint)
    if ("activeTrip" not in body and "trip" not in body
            and not any(isinstance(body.get(key), list) for key in ("cities", "transports"))):
        return "failed", "行商状态响应无效，未开启新行商"
    trip = _merchant_trip(body)
    trip_id = _safe_long(trip.get("id")) if trip else 0
    if trip is not None and trip_id <= 0:
        return "failed", "行商响应缺少 tripId"
    departure = task.get("merchantDeparture", {})
    if not isinstance(departure, dict) or (departure and (
        type(departure.get("previousTripId")) is not int or type(departure.get("prayer")) is not bool
        or type(departure.get("start")) is not bool
    )):
        return "failed", "行商出发记录无法确认，未求签或出发"
    observed = _safe_long(task.get("merchantActiveTripId"))
    if trip_id:
        if observed > 0 and observed != trip_id and trip_id in (
            _safe_long(task.get("merchantSettledTripId")), _safe_long(task.get("merchantRestartedAfterTripId")),
        ):
            return "success", "暂时只查到旧行程，等待当前行程确认，不求签或出发"
        if observed != trip_id or (departure and departure["previousTripId"] != trip_id):
            checkpoint_automation(task, merchantActiveTripId=trip_id,
                                  merchantDeparture=departure if departure.get("previousTripId") == trip_id else {})
            departure = task["merchantDeparture"]
    elif (_safe_long(task.get("merchantEndTime")) > now_ms
          or observed > 0 and observed != _safe_long(task.get("merchantSettledTripId"))):
        if _safe_long(task.get("merchantEndTime")) > now_ms:
            return "success", "上次行程暂未查到，等待确认，不求签或出发"
        history = automation_post(base_url, token, {"page": 1, "size": 20}, "rest/community/get-traveling-merchant-history")
        items = history.get("items")
        trip = next((item for item in items if isinstance(item, dict) and _safe_long(str(item.get("id"))) == observed
                     and item.get("status") == "SETTLED"), None) if isinstance(items, list) else None
        if trip is None:
            return "success", "上次行程暂未查到，等待确认，不求签或出发"
        trip_id = observed
    remembered = _merchant_remembered_config(task, trip)
    _remember_merchant_config(task, remembered)
    config = _merchant_start_config(request, remembered)
    auto_complete = request.get("merchantAutoComplete") is True
    end_time_ms = timestamp_millis(trip.get("endTime")) if trip else 0
    task["merchantEndTime"] = end_time_ms
    if trip and str(trip.get("status") or "").upper() != "SETTLED":
        task["notificationMerchantTransportType"] = _merchant_transport_type(trip, body.get("transports"))
        if not end_time_ms or now_ms < end_time_ms:
            task["nextRunAtOverride"] = _merchant_next_run(trip, now_ms)
            return "success", "行商进行中，等待完成"
        task["nextRunAtOverride"] = now_ms + 60_000
        return "success", "行商已到预计结束时间，等待服务端生成结算结果"
    last_notified = _safe_long(task.get("merchantLastNotifiedTripId"))
    notify = bool(trip and trip_id != last_notified)
    if notify:
        task["merchantLastNotifiedTripId"] = trip_id
    rewards = _merchant_rewards(trip, body.get("transports")) if trip else []
    message = _merchant_settlement_text(trip, rewards) + "，奖励待领取" if notify else "行商奖励待领取"
    if not trip:
        message = "当前没有进行中的行商"
    settled_trip_id = _safe_long(task.get("merchantSettledTripId"))
    if trip and auto_complete and trip_id != settled_trip_id:
        checkpoint_automation(task)
        try:
            settled = automation_post(
                base_url, token, {"tripId": trip_id},
                str(request.get("settleEndpoint") or "rest/community/settle-traveling-merchant"),
            )
            if settled.get("success") is not True:
                return "failed", "服务端未确认行商领奖，未求签或出发"
        except AutomationRejected as error:
            if not claim_reward_already_granted(str(error)):
                raise
            settled = {}
        settled_trip = _merchant_trip(settled)
        if settled_trip is not None and _safe_long(settled_trip.get("id")) != trip_id:
            return "failed", "领取响应的行程不一致，未求签或出发"
        checkpoint_automation(task, merchantSettledTripId=trip_id)
        task["merchantEndTime"] = 0
        settled_trip_id = trip_id
        if settled_trip:
            trip = settled_trip
            rewards = _merchant_rewards(trip, settled.get("transports", body.get("transports"))) or rewards
        rewards = _merchant_rewards(settled, None) or rewards
        message = _merchant_settlement_text(trip, rewards) + "，已领取行商奖励"
    elif trip and trip_id == settled_trip_id:
        message = "行商奖励已领取"
        task["merchantEndTime"] = 0
    can_start = auto_complete and (not trip or (
        trip_id == settled_trip_id and trip_id != _safe_long(task.get("merchantRestartedAfterTripId"))
    ))
    if can_start:
        if not config["cityCode"] or config["principal"] <= 0 or config["transportId"] < 0:
            return "failed", f"{message}（未能开启新行商：{_merchant_start_hint(config)}）"
        capacity = body.get("noTransportCapacity") if config["transportId"] == 0 else next((
            item.get("carryingCapacity") for item in (body.get("transports") or []) if isinstance(item, dict)
            and _safe_long(item.get("id")) == config["transportId"]), None)
        if type(capacity) is int and config["principal"] > capacity:
            return "failed", "本金超过当前运力，未求签或出发"
        previous_id = trip_id or settled_trip_id
        if departure.get("start"):
            return "success", "上次出发结果待确认，仅查询行程，不再求签或出发"
        def phase(**changes: bool) -> None:
            record = {"previousTripId": previous_id, "prayer": False, "start": False,
                      **task.get("merchantDeparture", {}), **changes}
            checkpoint_automation(task, merchantDeparture=record)

        blessing_details: dict[str, Any] = {}
        failure = ensure_taoist_blessing(base_url, token, request, request.get("blessingType"), {"SAFETY", "WEALTH"},
                                        blessing_details, lambda: phase(prayer=True), attempted=bool(departure.get("prayer")),
                                        merchant=task)
        if failure:
            blessing_details["skipped"] = f"{failure}，跳过祈禳"
        phase(prayer=bool(task.get("merchantDeparture", {}).get("prayer") or blessing_details.get("activeType")), start=True)
        try:
            started = automation_post(base_url, token, config,
                                      str(request.get("startEndpoint") or "rest/community/start-traveling-merchant"))
        except (AutomationRejected, AutomationPaused):
            phase(start=False)
            raise
        next_data = started
        next_trip = _merchant_trip(started) if started.get("success") is True else None
        if not next_trip:
            next_data = automation_post(base_url, token, {}, endpoint)
            next_trip = _merchant_trip(next_data)
        next_id = _safe_long(next_trip.get("id")) if next_trip else 0
        if next_id <= 0 or next_id == previous_id:
            return "success", f"{message}（出发结果待确认，等待新的行程 ID）{blessing_note(blessing_details)}"
        checkpoint_automation(task, merchantActiveTripId=next_id, merchantDeparture={}, merchantRestartedAfterTripId=previous_id)
        actual_transport = merchant_transport_preference({"merchantTransportId": next_trip.get("transportId")})
        _remember_merchant_config(task, {**config, "transportId": actual_transport if actual_transport is not None and actual_transport >= 0 else config["transportId"]})
        task["merchantEndTime"] = timestamp_millis(next_trip.get("endTime")) if next_trip else 0
        task["nextRunAtOverride"] = _merchant_next_run(next_trip, now_ms)
        catalog = next_data.get("transports")
        task["notificationMerchantTransportType"] = _merchant_transport_type(next_trip, catalog if isinstance(catalog, list) else body.get("transports"))
        started_message = "，已开启新行商" if trip_id else "，已按配置开启新行商"
        return "success", f"{message}{started_message}{blessing_note(blessing_details)}"
    task["nextRunAtOverride"] = now_ms + 4 * 3_600_000
    return "success", message


def _merchant_transport_type(trip: dict[str, Any] | None, catalog: Any) -> str:
    transport_id = _safe_long(str((trip or {}).get("transportId")))
    if transport_id > 0 and isinstance(catalog, list):
        for item in catalog:
            if isinstance(item, dict) and _safe_long(str(item.get("id"))) == transport_id:
                kind = str(item.get("transportType") or "").strip().upper()
                return kind if kind in {"HORSE", "SHIP"} else "NONE"
    return "NONE"


def _merchant_trip(body: Any) -> dict[str, Any] | None:
    for key in ("activeTrip", "trip"):
        trip = body.get(key)
        if trip is not None:
            if not isinstance(trip, dict) or not 0 < _safe_long(str(trip.get("id"))) <= 2**63 - 1:
                raise AutomationReplyError("行程数据无效，未继续行商")
            return trip
    return None


def _merchant_next_run(trip: dict[str, Any] | None, now_ms: int) -> int:
    end_time = timestamp_millis(trip.get("endTime")) if trip else 0
    return end_time + 60_000 if end_time > now_ms else now_ms + 5 * 60_000


def _merchant_remembered_config(task: dict[str, Any], trip: Any) -> dict[str, Any]:

    trip = trip if isinstance(trip, dict) else {}
    return {
        "cityCode": str(trip.get("cityCode") or task.get("merchantLastCityCode") or "").strip(),
        "transportId": bounded_config_int(trip.get("transportId", task.get("merchantLastTransportId", 0)), 0, 0),
        "principal": bounded_config_int(trip.get("principal") or task.get("merchantLastPrincipal", 0), 0, 0),
    }


def _merchant_start_config(request: dict[str, Any], remembered: dict[str, Any]) -> dict[str, Any]:

    transport = merchant_transport_preference(request)
    return {
        "cityCode": str(request.get("merchantCityCode") or "").strip() or remembered.get("cityCode", ""),
        "transportId": remembered.get("transportId", 0) if transport is None else transport,
        "principal": bounded_config_int(request.get("merchantPrincipal", 0), 0, 0) or remembered.get("principal", 0),
    }


def _merchant_start_hint(config: dict[str, Any]) -> str:
    if not config.get("cityCode"):
        return "缺少城池"
    if int(config.get("transportId") or 0) < 0:
        return "车马配置无效"
    if int(config.get("principal") or 0) <= 0:
        return "缺少本金"
    return "参数不完整"


def _remember_merchant_config(task: dict[str, Any], config: dict[str, Any]) -> None:
    task["merchantLastCityCode"] = config.get("cityCode", "")
    task["merchantLastTransportId"] = config.get("transportId", 0)
    task["merchantLastPrincipal"] = config.get("principal", 0)


def execute_task(task: dict[str, Any]) -> tuple[str, str]:
    try:
        if task.get("taskType") == "http":
            return execute_http_task(task)
        if task.get("taskType") == "traveling_merchant":
            return execute_traveling_merchant_task(task)
        if task.get("taskType") in {"yeshe_checkin", "yeshe_draw_card", "cloud_auto_read", "pawn"}:
            return execute_reamicro_task(task)
        return "failed", f"未知任务类型：{task.get('taskType')}"
    except AutomationPaused as error:
        return "paused", str(error)
    except Exception as error:
        return "failed", redact_message(str(error))


async def verify_reamicro_secret(token: str, base_url: str) -> tuple[bool, str]:
    status_code, body, raw = await asyncio.to_thread(
        json_http_request,
        base_url,
        token,
        {"pageNum": 1, "pageSize": 1},
        "rest/reader/get-read-record-list",
    )
    if 200 <= status_code < 300:
        business_error = reamicro_business_error(body)
        if business_error:
            return False, business_error
        return True, "验证成功"
    return False, f"HTTP {status_code} {redact_message(raw)}"


def update_credential_health(
    credential_id: str, success: bool, message: str, used: bool = False, *,
    expected_owner: str | None = None, expected_secret_encrypted: str | None = None,
) -> bool:
    store = runtime.get_state_store()
    store.initialize()
    # 读取、版本核对和单凭据更新共用数据库写事务，等待锁后也重新核对。
    with store.lock, store.connect() as connection:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute(
            "SELECT body FROM state_documents WHERE namespace = ? AND document_key = ?",
            ("credentials", credential_id),
        ).fetchone()
        if not row:
            return False
        try:
            credential = json.loads(row[0])
        except (TypeError, ValueError):
            return False
        if not isinstance(credential, dict):
            return False
        if expected_owner is not None and credential.get("owner") != expected_owner:
            return False
        if (expected_secret_encrypted is not None
                and str(credential.get("secretEncrypted", "")) != expected_secret_encrypted):
            return False
        now = int(datetime.now(timezone.utc).timestamp() * 1000)
        if used:
            credential["lastUsedAt"] = now
        if success:
            credential["lastVerifiedAt"] = now
            credential["lastVerifyMessage"] = message
            credential["verifyFailures"] = 0
        else:
            credential["lastFailedAt"] = now
            credential["lastVerifyMessage"] = message
            credential["verifyFailures"] = int(credential.get("verifyFailures", 0)) + 1
            if credential["verifyFailures"] >= 3:
                credential["enabled"] = False
        credential["updatedAt"] = now
        connection.execute(
            "UPDATE state_documents SET body = ?, updated_at = ? WHERE namespace = ? AND document_key = ?",
            (json.dumps(credential, ensure_ascii=False, separators=(",", ":")),
             datetime.now(timezone.utc).isoformat(), "credentials", credential_id),
        )
        return True
