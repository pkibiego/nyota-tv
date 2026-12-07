from ipaddress import IPv4Network

import pytest

from nyota_control.services.enrolment import (
    AddressPoolExhausted,
    allocate_address,
)


def test_allocates_lowest_free_host_and_skips_server():
    network = IPv4Network("10.66.0.0/24")
    assert allocate_address(network, "10.66.0.1", set()) == "10.66.0.2"
    assert allocate_address(network, "10.66.0.1", {"10.66.0.2"}) == "10.66.0.3"


def test_pool_exhaustion():
    network = IPv4Network("10.66.0.0/30")
    with pytest.raises(AddressPoolExhausted):
        allocate_address(network, "10.66.0.1", {"10.66.0.2"})
