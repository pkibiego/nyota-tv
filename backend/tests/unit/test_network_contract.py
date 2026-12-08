import pytest

from nyota_control.config import Settings


def test_default_network_contract_matches_deployment():
    settings = Settings()
    settings.validate_network_contract()
    assert settings.tunnel_subnet == "10.67.0.0/24"
    assert settings.server_tunnel_ip == "10.67.0.1"
    assert settings.dns_address == "10.67.0.1"


def test_mismatched_network_contract_is_rejected():
    settings = Settings(
        tunnel_subnet="10.67.0.0/24",
        server_tunnel_ip="10.66.0.1",
        dns_address="10.67.0.1",
    )
    with pytest.raises(ValueError):
        settings.validate_network_contract()
