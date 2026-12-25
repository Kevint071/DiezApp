import pytest

from diezapp.navigation.resume_route import MAX_AGE_SECONDS, ResumeRoute


class Clock:
    now = 1000.0

    def __call__(self):
        return self.now


@pytest.fixture
def clock():
    return Clock()


@pytest.fixture
def resume(clock):
    stored = {}
    return ResumeRoute(stored.get, stored.__setitem__, clock)


def test_nothing_to_resume_after_the_picker_returns(resume):
    with resume.hold("/settings"):
        pass

    assert resume.take() is None


def test_resumes_once_if_the_app_was_dropped_behind_the_picker(resume):
    resume.hold("/settings").__enter__()

    assert resume.take() == "/settings"
    assert resume.take() is None


def test_resumes_when_the_old_session_is_closed_first(resume):
    # Android destroyed only the screen: Flet fails the pending picker call.
    with pytest.raises(RuntimeError), resume.hold("/settings"):
        raise RuntimeError("Session closed")

    assert resume.take() == "/settings"


def test_an_old_picker_does_not_change_where_the_app_opens(resume, clock):
    resume.hold("/settings").__enter__()
    clock.now += MAX_AGE_SECONDS + 1

    assert resume.take() is None
