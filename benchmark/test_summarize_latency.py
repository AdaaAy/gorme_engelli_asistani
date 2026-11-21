import unittest

from summarize_latency import camera_flow_stats, summarize


class CameraFlowStatsTest(unittest.TestCase):
    def test_detects_selection_of_an_older_ready_frame(self):
        frames = {
            10: {"CAMERA_FRAME_AVAILABLE": 12, "DETECTION_STARTED": 35},
            20: {"CAMERA_FRAME_AVAILABLE": 22},
            40: {"CAMERA_FRAME_AVAILABLE": 42, "DETECTION_STARTED": 45},
        }
        result = camera_flow_stats(frames)
        self.assertEqual(result["n_available_frames"], 3)
        self.assertEqual(result["n_available_frames_without_detection"], 1)
        self.assertEqual(result["n_compared_detection_frames"], 2)
        self.assertEqual(result["n_detections_with_newer_available_frame"], 1)

    def test_excludes_frames_that_became_ready_after_detection(self):
        frames = {
            20: {"CAMERA_FRAME_AVAILABLE": 35},
            10: {"CAMERA_FRAME_AVAILABLE": 12, "DETECTION_STARTED": 30},
        }
        self.assertEqual(
            camera_flow_stats(frames)["n_detections_with_newer_available_frame"], 0
        )

    def test_old_recordings_keep_their_audio_latency(self):
        events = [
            dict(run_id="old", frame_ts_ns=1, stage=stage, t_ns=time)
            for stage, time in [
                ("AUDIO_REQUESTED", 200_000_000), ("FRAME_ANALYSIS_STARTED", 0)
            ]
        ]
        result = next(summarize(events))
        self.assertEqual(result["analysis_to_audio_request_p95_ms"], 200)
        self.assertEqual(result["camera_flow"], {})

    def test_camera_events_do_not_inflate_processed_frame_count(self):
        events = [
            dict(run_id="new", frame_ts_ns=frame, stage=stage, t_ns=time)
            for frame, stage, time in [
                (10, "CAMERA_FRAME_AVAILABLE", 12),
                (20, "CAMERA_FRAME_AVAILABLE", 22),
                (10, "FRAME_ANALYSIS_STARTED", 10),
                (10, "DETECTION_STARTED", 35),
            ]
        ]
        result = next(summarize(events))
        self.assertEqual(result["n_analyzed_frames"], 1)
        self.assertEqual(result["camera_flow"]["n_available_frames"], 2)


class ExperimentSummaryTest(unittest.TestCase):
    def events(self):
        def event(stage, time, frame=1, **details):
            return dict(run_id="g01", stage=stage, t_ns=time, frame_ts_ns=frame, **details)
        return [
            event("SESSION_STARTED", 0, None, scene_id="S01", detector_model="test.onnx"),
            event("FRAME_ANALYSIS_STARTED", 1),
            event("FRAME_ANALYSIS_STARTED", 0),  # duplicate keeps earliest
            event("GUIDANCE_EMITTED", 2),
            event("DECISION_EVALUATED", 3, decision_id="1", guidance="STOP_AND_SCAN", stop_reason="LOW_CONFIDENCE"),
            event("AUDIO_SUPPRESSED", 4, decision_id="1", filter_reason="SPEECH_BUSY"),
            event("DECISION_EVALUATED", 5, decision_id="2", guidance="WARN"),
            event("AUDIO_REQUESTED", 6, decision_id="2"),
            event("DECISION_EVALUATED", 7, None, decision_id="3", guidance="STOP_AND_SCAN", event_source="NON_FRAME", stop_reason="CAMERA_UNAVAILABLE"),
            event("AUDIO_UNAVAILABLE", 8, None, decision_id="3", failure_reason="NO_AUDIO_ACCEPTED"),
            event("FRAME_ANALYSIS_STARTED", 9, 2),
            event("ANALYSIS_FAILED", 10, 2, failure_reason="DETECTION_EXCEPTION"),
            event("DECISION_EVALUATED", 11, 4, decision_id="4", guidance="WARN"),
        ]

    def test_reordering_and_repeated_summary_are_identical(self):
        import random
        events = self.events()
        expected = list(summarize(events))
        for seed in range(10):
            random.Random(seed).shuffle(events)
            self.assertEqual(expected, list(summarize(events)))
        self.assertEqual(expected, list(summarize(self.events())))

    def test_failure_incomplete_and_non_frame_counts(self):
        result = next(summarize(self.events()))
        self.assertEqual(result["n_analysis_failed"], 1)
        self.assertEqual(result["n_incomplete_analysis_frames"], 1)
        self.assertEqual(result["n_non_frame_decisions"], 1)
        self.assertEqual(result["n_frames_with_multiple_decisions"], 1)
        self.assertEqual(result["n_decisions_without_audio_outcome"], 1)
        self.assertEqual(result["n_events_without_analysis_start"], 3)
        self.assertEqual(result["suppression_reasons"], {"SPEECH_BUSY": 1})
        self.assertFalse(result["session_ended"])
        self.assertIn("device_model", result["missing_metadata"])
        self.assertEqual(result["metadata"]["scene_id"], "S01")

    def test_missing_analysis_does_not_create_latency(self):
        rows = [dict(run_id="x", frame_ts_ns=None, stage="AUDIO_REQUESTED", t_ns=50)]
        result = next(summarize(rows))
        self.assertEqual(result["n_latency_samples"], 0)
        self.assertEqual(result["n_audio_requested"], 1)
        self.assertEqual(result["n_events_without_analysis_start"], 1)

    def test_run_order_is_stable(self):
        rows = [dict(run_id=run, frame_ts_ns=1, stage="FRAME_ANALYSIS_STARTED", t_ns=0)
                for run in ["z", "a"]]
        self.assertEqual([r["run_id"] for r in summarize(rows)], ["a", "z"])


if __name__ == "__main__":
    unittest.main()
