import tempfile
import unittest
from pathlib import Path

from compare_walk_models import summarize


class CompareWalkModelsTest(unittest.TestCase):
    header = (
        "model,scene,repeat,expected,result,wrong_warnings,"
        "onset_to_correct_audio_ms,frame_to_correct_audio_ms"
    )

    def report(self, *rows):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "trials.csv"
            path.write_text("\n".join((self.header, *rows)), encoding="utf-8")
            return summarize(path)

    def test_misses_and_errors_are_not_counted_as_zero_ms(self):
        report = self.report(
            "A,minder,1,obstacle,correct,1,1500,800",
            "A,kontrol,1,control,no_correct,0,,",
            "B,minder,1,obstacle,error,0,,",
            "B,kontrol,1,control,no_correct,1,,",
        )
        self.assertTrue(report["paired"])
        self.assertEqual(report["models"]["A"]["wrong_warnings"], 1)
        self.assertEqual(report["models"]["A"]["onset_to_audio"]["p95_ms"], 1500)
        self.assertEqual(report["models"]["B"]["miss_rate"], 1)
        self.assertIsNone(report["models"]["B"]["frame_to_audio"]["median_ms"])
        self.assertEqual(report["models"]["B"]["control_alarm_opportunities"], 1)

    def test_unpaired_and_duplicate_scenes(self):
        first = "A,minder,1,obstacle,no_correct,0,,"
        second = "B,terlik,1,obstacle,no_correct,0,,"
        self.assertFalse(self.report(first, second)["paired"])
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            self.report(first, first)

    def test_failed_control_does_not_count_as_successful_silence(self):
        result = self.report("A,kontrol,1,control,error,0,,")["models"]["A"]
        self.assertEqual(result["control_without_alarm_or_error"], 0)
        self.assertEqual(result["error_opportunities"], 1)

    def test_missing_frame_timing_does_not_erase_correct_warning(self):
        result = self.report("A,minder,1,obstacle,correct,0,1200,")["models"]["A"]
        self.assertEqual(result["correct_opportunities"], 1)
        self.assertEqual(result["onset_to_audio"]["n"], 1)
        self.assertEqual(result["frame_to_audio"]["n"], 0)


if __name__ == "__main__":
    unittest.main()
