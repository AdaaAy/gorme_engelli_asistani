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


if __name__ == "__main__":
    unittest.main()
