import argparse
from bisect import bisect_left
from collections import Counter, defaultdict
import json
from math import ceil


DETECTION_PHASES = {
    "camera_copy": ("FRAME_ANALYSIS_STARTED", "FRAME_READY"),
    "frame_wait": ("FRAME_READY", "DETECTION_STARTED"),
    "input_preparation": ("DETECTION_STARTED", "MODEL_INFERENCE_STARTED"),
    "model_inference": ("MODEL_INFERENCE_STARTED", "MODEL_INFERENCE_FINISHED"),
    "segmentation": ("SEGMENTATION_STARTED", "SEGMENTATION_FINISHED"),
    "output_processing": ("MODEL_INFERENCE_FINISHED", "INFERENCE_DONE"),
}


def duration_ms(stages, start, end):
    first, last = stages.get(start), stages.get(end)
    if first is not None and last is not None and last >= first:
        return (last - first) / 1_000_000
    return None


def camera_flow_stats(frames):
    available = sorted(
        (stages["CAMERA_FRAME_AVAILABLE"], frame)
        for frame, stages in frames.items() if "CAMERA_FRAME_AVAILABLE" in stages
    )
    if not available:
        return {}
    ready_times = [time for time, _ in available]
    newest_frames = []
    newest = -1
    for _, frame in available:
        newest = max(newest, frame)
        newest_frames.append(newest)
    compared = 0
    older_selected = 0
    for frame, stages in frames.items():
        detection = stages.get("DETECTION_STARTED")
        if detection is None or "CAMERA_FRAME_AVAILABLE" not in stages:
            continue
        index = bisect_left(ready_times, detection) - 1
        if index >= 0:
            compared += 1
            older_selected += newest_frames[index] > frame
    callbacks = sorted(frame for _, frame in available)
    intervals_ms = sorted(
        (last - first) / 1_000_000 for first, last in zip(callbacks, callbacks[1:])
    )
    return {
        "n_available_frames": len(available),
        "n_available_frames_without_detection": sum(
            "DETECTION_STARTED" not in frames[frame] for _, frame in available
        ),
        "n_compared_detection_frames": compared,
        "n_detections_with_newer_available_frame": older_selected,
        "camera_callback_interval_p95_ms": (
            intervals_ms[ceil(0.95 * len(intervals_ms)) - 1] if intervals_ms else None
        ),
    }


def summarize(events):
    runs = defaultdict(list)
    for event in events:
        runs[event["run_id"]].append(event)

    for run_id in sorted(runs):
        rows = sorted(runs[run_id], key=lambda row: (row["t_ns"], json.dumps(row, sort_keys=True)))
        starts = {}
        requests = {}
        frames = defaultdict(dict)
        counts = Counter()
        for event in rows:
            stage = event["stage"]
            frame = event.get("frame_ts_ns")
            time_ns = event["t_ns"]
            counts[stage] += 1
            if frame is None:
                continue
            stages = frames[frame]
            stages[stage] = min(time_ns, stages.get(stage, time_ns))
            if stage == "FRAME_ANALYSIS_STARTED":
                starts[frame] = min(time_ns, starts.get(frame, time_ns))
            elif stage == "AUDIO_REQUESTED":
                requests[frame] = min(time_ns, requests.get(frame, time_ns))

        durations = {
            frame: (request - starts[frame]) / 1_000_000
            for frame, request in requests.items()
            if frame in starts and request >= starts[frame]
        }
        samples = sorted(durations.values())
        phase_stats = {}
        for name, (start, end) in DETECTION_PHASES.items():
            phase_samples = sorted(
                duration for stages in frames.values()
                if (duration := duration_ms(stages, start, end)) is not None
            )
            if phase_samples:
                phase_stats[name] = {
                    "samples": len(phase_samples),
                    "p95_ms": phase_samples[ceil(0.95 * len(phase_samples)) - 1],
                }
        slowest_audio_phases = {}
        if durations and phase_stats:
            slowest = max(sorted(durations), key=durations.get)
            slowest_audio_phases = {
                name: duration_ms(frames[slowest], start, end)
                for name, (start, end) in DETECTION_PHASES.items()
            }
        metadata_rows = [row for row in rows if row["stage"] == "SESSION_STARTED"]
        def context(row):
            return {key: value for key, value in row.items()
                    if key not in {"run_id", "stage", "t_ns", "frame_ts_ns", "schema_version"}}
        metadata = context(metadata_rows[0]) if metadata_rows else {}
        required_metadata = [
            "device_model", "android_version", "commit", "source_dirty", "apk_version",
            "detector_model", "detector_sha256", "detector_input_shape", "engine",
            "camera_source", "depth_model", "scene_id", "lighting", "camera_height_cm",
            "image_orientation", "distance_m", "thermal_state",
        ]
        if metadata.get("depth_model") not in {None, "ARCORE", "DISABLED"}:
            required_metadata += ["depth_sha256", "depth_input_shape"]
        decisions = [row for row in rows if row["stage"] == "DECISION_EVALUATED"]
        outcomes = [row for row in rows if row["stage"] in
                    {"AUDIO_REQUESTED", "AUDIO_SUPPRESSED", "AUDIO_UNAVAILABLE"}]
        outcome_ids = {row.get("decision_id") for row in outcomes}
        decision_ids = {row.get("decision_id") for row in decisions}
        produced = {row["decision_id"]: row for row in rows
                    if row["stage"] == "GUIDANCE_EMITTED" and row.get("decision_id") is not None}
        # Önceki v2 kayıtlarında kimlik yalnızca değerlendirmede vardı.
        known_decisions = {row["decision_id"]: row for row in decisions if row.get("decision_id") is not None}
        known_decisions.update(produced)
        decision_rows = list(known_decisions.values())
        yield {
            "metadata": metadata,
            "missing_metadata": sorted(key for key in required_metadata
                                       if metadata.get(key) in {None, "", "UNKNOWN"}),
            "n_metadata_conflicts": sum(context(row) != metadata for row in metadata_rows[1:]),
            "session_ended": counts["SESSION_ENDED"] > 0,
            "n_analysis_failed": counts["ANALYSIS_FAILED"],
            "n_audio_requests_without_analysis_start": sum(row["stage"] == "AUDIO_REQUESTED" and
                (row.get("frame_ts_ns") is None or row["frame_ts_ns"] not in starts) for row in rows),
            "failure_reasons": dict(sorted(Counter(row.get("failure_reason", "UNKNOWN")
                for row in rows if row["stage"] in {"ANALYSIS_FAILED", "AUDIO_UNAVAILABLE"}).items())),
            "n_incomplete_analysis_frames": sum("GUIDANCE_EMITTED" not in frames[frame]
                                                for frame in starts),
            "n_decisions": len(decisions),
            "n_produced_decisions": len(produced),
            "n_decisions_without_evaluation": sum(id not in decision_ids for id in produced),
            "n_frames_with_multiple_decisions": sum(count > 1 for count in Counter(
                row["frame_ts_ns"] for row in decision_rows if row.get("frame_ts_ns") is not None).values()),
            "n_decisions_without_audio_outcome": sum(row.get("guidance") != "CLEAR" and
                row.get("decision_id") not in outcome_ids for row in decision_rows),
            "n_audio_outcomes_without_decision": sum(row.get("decision_id") not in known_decisions
                                                      for row in outcomes),
            "n_non_frame_decisions": sum(row.get("event_source") == "NON_FRAME" for row in decision_rows),
            "n_events_without_analysis_start": sum(row["stage"] in
                {"GUIDANCE_EMITTED", "DECISION_EVALUATED", "AUDIO_REQUESTED", "AUDIO_SUPPRESSED", "AUDIO_UNAVAILABLE", "ANALYSIS_FAILED"}
                and (row.get("frame_ts_ns") is None or row["frame_ts_ns"] not in starts) for row in rows),
            "decision_types": dict(sorted(Counter(row.get("guidance", "UNKNOWN") for row in decision_rows).items())),
            "stop_reasons": dict(sorted(Counter(row.get("stop_reason", "UNKNOWN") for row in decision_rows
                                                 if row.get("guidance") == "STOP_AND_SCAN").items())),
            "suppression_reasons": dict(sorted(Counter(row.get("filter_reason", "UNKNOWN") for row in outcomes
                                                       if row["stage"] == "AUDIO_SUPPRESSED").items())),
            "run_id": run_id,
            "n_analyzed_frames": len(starts),
            "n_audio_requested": counts["AUDIO_REQUESTED"],
            "n_audio_suppressed": counts["AUDIO_SUPPRESSED"],
            "n_audio_unavailable": counts["AUDIO_UNAVAILABLE"],
            "n_request_frames_without_sample": len(requests) - len(samples),
            "n_latency_samples": len(samples),
            "analysis_to_audio_request_p50_ms": (
                samples[ceil(0.50 * len(samples)) - 1] if samples else None
            ),
            "analysis_to_audio_request_p95_ms": (
                samples[ceil(0.95 * len(samples)) - 1] if samples else None
            ),
            "analysis_to_audio_request_max_ms": samples[-1] if samples else None,
            "detection_phases": phase_stats,
            "slowest_audio_request_detection_phases_ms": slowest_audio_phases,
            "camera_flow": camera_flow_stats(frames),
        }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("jsonl", type=argparse.FileType(encoding="utf-8-sig"))
    with parser.parse_args().jsonl as source:
        events = (json.loads(line) for line in source if line.lstrip().startswith("{"))
        for run in summarize(events):
            print(json.dumps(run, sort_keys=True))
