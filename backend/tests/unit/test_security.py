import base64

import pytest

from nyota_control.security import (
    constant_time_equal,
    hash_password,
    hash_token,
    new_token,
    rate_key,
    validate_interface_name,
    validate_wireguard_key,
    verify_password,
)


def test_password_hashing_round_trip():
    digest = hash_password("correct horse battery staple")
    assert digest != "correct horse battery staple"
    assert verify_password("correct horse battery staple", digest)
    assert not verify_password("wrong", digest)


def test_tokens_are_random_and_hash_deterministically():
    first = new_token()
    second = new_token()
    assert first != second
    assert hash_token(first) == hash_token(first)
    assert hash_token(first) != hash_token(second)


def test_constant_time_equal():
    assert constant_time_equal("abc", "abc")
    assert not constant_time_equal("abc", "abd")


def test_wireguard_key_validation():
    valid = base64.b64encode(b"x" * 32).decode()
    assert validate_wireguard_key(valid) == valid
    with pytest.raises(ValueError):
        validate_wireguard_key(base64.b64encode(b"short").decode())
    with pytest.raises(ValueError):
        validate_wireguard_key("not-base64!")


def test_interface_name_validation():
    assert validate_interface_name("wg-nyota") == "wg-nyota"
    with pytest.raises(ValueError):
        validate_interface_name("wg0; rm -rf /")


def test_rate_keys_are_stable_and_scoped():
    assert rate_key("127.0.0.1", "alice") == rate_key("127.0.0.1", "alice")
    assert rate_key("127.0.0.1", "alice") != rate_key("127.0.0.1", "bob")
