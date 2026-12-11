from functools import lru_cache
from ipaddress import ip_address, ip_network

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="NYOTA_",
        env_file=".env",
        extra="ignore",
    )

    env: str = "development"
    database_url: str = "sqlite+pysqlite:///./nyota.db"
    public_base_url: str = "https://nyota.tands.co.ke"
    tunnel_subnet: str = "10.67.0.0/24"
    server_tunnel_ip: str = "10.67.0.1"
    wg_interface: str = "wg-nyota"
    wg_endpoint: str = "nyota.tands.co.ke:51821"
    wg_server_public_key: str = ""
    wg_helper: str = ""
    dns_address: str = "10.67.0.1"
    session_ttl_minutes: int = 720
    mfa_encryption_key: str = ""
    cookie_secure: bool = True
    adguard_url: str = "http://127.0.0.1:3000"
    adguard_username: str = ""
    adguard_password: str = ""
    adguard_allowlist_filter_url: str = "http://127.0.0.1:8001/internal/allowlist.txt"
    # Keep /docs, /redoc and /openapi.json closed unless explicitly enabled. Defaults to
    # on only in development so the interactive docs stay handy locally.
    expose_docs: bool | None = None
    rate_limit_login: str = "5/15m"
    # Harder ceiling for a single source IP, so one password cannot be sprayed across
    # many usernames while staying under the per-(ip, username) bucket above.
    rate_limit_login_ip: str = "25/15m"
    rate_limit_enrol: str = "10/15m"
    rate_limit_heartbeat: str = "120/m"
    rate_limit_pair_request: str = "10/15m"
    rate_limit_pair_status: str = "120/m"
    allowed_hosts: str = "nyota.tands.co.ke,localhost,127.0.0.1,testserver"

    def validate_network_contract(self) -> None:
        network = ip_network(self.tunnel_subnet, strict=False)
        server = ip_address(self.server_tunnel_ip)
        dns = ip_address(self.dns_address)
        if network.version != 4:
            raise ValueError("tunnel_subnet must be IPv4")
        if server not in network:
            raise ValueError("server_tunnel_ip must belong to tunnel_subnet")
        if dns not in network:
            raise ValueError("dns_address must belong to tunnel_subnet")
        if server == network.network_address or server == network.broadcast_address:
            raise ValueError("server_tunnel_ip must be a usable host address")

    @property
    def docs_enabled(self) -> bool:
        if self.expose_docs is not None:
            return self.expose_docs
        return self.env == "development"

    @property
    def trusted_hosts(self) -> list[str]:
        return [host.strip() for host in self.allowed_hosts.split(",") if host.strip()]


@lru_cache
def get_settings() -> Settings:
    return Settings()
