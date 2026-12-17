import importlib.util
from pathlib import Path
import unittest


spec = importlib.util.spec_from_file_location(
    "wait_for_gesture_ui", Path(__file__).parents[1] / "wait_for_gesture_ui.py"
)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class BootUiGuardTest(unittest.TestCase):
    home = "com.google.android.apps.nexuslauncher"
    launcher_anr = f"I am_anr  : [0,123,{home},0,reason]"

    def test_requires_resolved_home_window_and_application(self):
        output = f"priority=0\n{self.home}/.Launcher\n"
        self.assertEqual(self.home, module.parse_home(output))
        self.assertIsNone(module.parse_home("com.android.settings/.FallbackHome"))
        state = f"  mCurrentFocus=Window{{aaa u0 {self.home}/.Launcher}}\n"
        state += f"  mFocusedApp=ActivityRecord{{bbb u0 {self.home}/.Launcher t1}}\n"
        self.assertTrue(module.focused_home(state, self.home))
        self.assertFalse(module.focused_home(
            state.replace(f" {self.home}/.Launcher", " Application Not Responding", 1), self.home))

    def test_only_confirmed_launcher_anr_is_retryable(self):
        module.reject_anrs("--------- beginning of events", self.home)
        with self.assertRaises(module.BootNotReady):
            module.reject_anrs(self.launcher_anr, self.home)
        with self.assertRaises(module.UnexpectedAnr):
            module.reject_anrs(self.launcher_anr + "\nI am_anr  : [0,124,com.example.keyboard,0,reason]",
                               self.home)

    def test_unparseable_anr_fails_closed(self):
        with self.assertRaises(module.UnexpectedAnr):
            module.reject_anrs("I am_anr: unknown event shape", self.home)
