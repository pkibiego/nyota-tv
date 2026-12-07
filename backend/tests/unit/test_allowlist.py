import pytest

from nyota_control.services.allowlist import normalize_domain


def test_domain_normalization():
    assert normalize_domain(" Example.COM. ") == "example.com"
    assert normalize_domain("münich.example") == "xn--mnich-kva.example"
    with pytest.raises(ValueError):
        normalize_domain("https://example.com/path")
    with pytest.raises(ValueError):
        normalize_domain("*.example.com")
    with pytest.raises(ValueError):
        normalize_domain("localhost")
