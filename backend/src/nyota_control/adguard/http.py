import base64
import json
import urllib.error
import urllib.request

from nyota_control.adguard.base import AdGuardUnavailable
from nyota_control.config import Settings


class HttpAdGuardClient:
    def __init__(self, settings: Settings, timeout: float = 8.0):
        self.base_url = settings.adguard_url.rstrip("/")
        self.username = settings.adguard_username
        self.password = settings.adguard_password
        self.filter_url = settings.adguard_allowlist_filter_url
        self.timeout = timeout

    def _request(self, method: str, path: str, payload: dict | None = None):
        data = json.dumps(payload).encode() if payload is not None else None
        credentials = base64.b64encode(
            f"{self.username}:{self.password}".encode()
        ).decode()
        request = urllib.request.Request(
            self.base_url + path,
            data=data,
            method=method,
            headers={
                "Authorization": f"Basic {credentials}",
                "Content-Type": "application/json",
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                body = response.read()
                if not body:
                    return {}
                try:
                    return json.loads(body)
                except json.JSONDecodeError:
                    return {"text": body.decode(errors="replace")}
        except urllib.error.HTTPError as error:
            detail = error.read().decode(errors="replace") or str(error)
            raise AdGuardUnavailable(detail) from error
        except (urllib.error.URLError, TimeoutError, ValueError) as error:
            raise AdGuardUnavailable(str(error)) from error

    def health(self) -> bool:
        try:
            self._request("GET", "/control/status")
            return True
        except AdGuardUnavailable:
            return False

    def statistics(self) -> dict:
        return self._request("GET", "/control/stats")

    def filtering_status(self) -> dict:
        return self._request("GET", "/control/filtering/status")

    def apply_allowlist(self, domains: list[str]) -> None:
        status = self.filtering_status()
        filters = status.get("filters", [])
        if not any(item.get("url") == self.filter_url for item in filters):
            try:
                self._request(
                    "POST",
                    "/control/filtering/add_url",
                    {
                        "name": "Nyota Allowlist",
                        "url": self.filter_url,
                        "whitelist": False,
                    },
                )
            except AdGuardUnavailable as error:
                if "already exists" not in str(error):
                    raise
        self._request("POST", "/control/filtering/refresh", {"whitelist": False})

    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]:
        payload = self._request("GET", "/control/querylog?limit=200")
        result = []
        for entry in payload.get("data", []):
            question = entry.get("question") or {}
            domain = question.get("name") or entry.get("domain")
            if not domain:
                continue
            result.append(
                {
                    "domain": domain,
                    "status": entry.get("status", "unknown"),
                    "timestamp": entry.get("time") or entry.get("timestamp"),
                }
            )
        return result[:limit]

    def clear_query_log(self) -> None:
        self._request("POST", "/control/querylog_clear", {})
