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

    for run_id, rows in runs.items():
        starts = {}
        requests = {}
        frames = defaultdict(dict)
        counts = Counter()
        for event in rows:
            stage = event["stage"]
            frame = event["frame_ts_ns"]
            time_ns = event["t_ns"]
            counts[stage] += 1
            stages = frames[frame]
            stages[stage] = min(time_ns, stages.get(stage, time_ns))
            if stage == "FRAME_ANALYSIS_STARTED":
                starts[frame] = time_ns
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
            slowest = max(durations, key=durations.get)
            slowest_audio_phases = {
                name: duration_ms(frames[slowest], start, end)
                for name, (start, end) in DETECTION_PHASES.items()
            }
        yield {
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
            print(json.dumps(run))
