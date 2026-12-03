"""Schema boundaries mirrored by the native profile and create-form guidance.

These tests verify the server contract, not native rendering or UI validation.
"""
import pytest
from pydantic import ValidationError

from app.schemas import ClubCreate, EventCreate, ProfileUpdate


def test_profile_length_boundaries_count_unicode_codepoints():
    profile = ProfileUpdate(display_name="😀" * 100, bio="a" * 1000, location_general="b" * 100)
    assert len(profile.display_name) == 100
    for field, value in [("display_name", ""), ("display_name", "😀" * 101),
                         ("bio", "a" * 1001), ("location_general", "b" * 101)]:
        with pytest.raises(ValidationError):
            ProfileUpdate(**{"display_name": "name", field: value})


def test_club_create_field_boundaries():
    club = ClubCreate(name="n" * 200, username="a_1", description="x" * 3000, location_general="l" * 100)
    assert club.username == "a_1"
    for overrides in [{"name": ""}, {"name": "n" * 201}, {"username": "a-b"},
                      {"username": "ab"}, {"description": "d" * 3001}, {"location_general": "l" * 101}]:
        with pytest.raises(ValidationError):
            ClubCreate(**({"name": "Club", "username": "club"} | overrides))


def test_event_create_field_boundaries():
    base = {"title": "Event", "starts_at": "2027-06-01T18:30:00Z"}
    event = EventCreate(**(base | {"title": "😀" * 200, "location_general": "l" * 200, "max_attendance": 10000}))
    assert event.max_attendance == 10000
    for overrides in [{"title": ""}, {"title": "😀" * 201}, {"description": "d" * 3001},
                      {"location_general": "l" * 201}, {"max_attendance": 0}, {"max_attendance": 10001}]:
        with pytest.raises(ValidationError):
            EventCreate(**(base | overrides))


def test_register_field_length_boundaries():
    from app.schemas import Register

    base = {"email": "member@example.com", "username": "runner", "display_name": "Member", "password": "a" * 10}
    assert Register(**(base | {"username": "RUNNER", "password": "😀" * 128})).username == "runner"
    for overrides in [{"username": "ab"}, {"username": "a" * 31}, {"display_name": ""},
                      {"display_name": "😀" * 101}, {"password": "a" * 9}, {"password": "😀" * 129}]:
        with pytest.raises(ValidationError):
            Register(**(base | overrides))
