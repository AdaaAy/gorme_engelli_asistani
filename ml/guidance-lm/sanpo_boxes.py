"""SANPO RGB panoptic masks to YOLO labels with fail-closed instance handling."""
import numpy as np

SANPO = {12: 0, 23: 1, 24: 2, 28: 3, 5: 4, 15: 5}
MIN_PIXELS = 20


class AmbiguousInstanceError(ValueError):
    """Pole/tree pixels without an instance identity cannot define object boxes."""


def mask_boxes(mask):
    if mask.ndim != 3 or mask.shape[2] != 3:
        raise ValueError("Expected RGB SANPO mask")
    instances = mask[:, :, 1].astype(np.int32) * 256 + mask[:, :, 2]
    boxes = []
    for source_id, class_id in SANPO.items():
        semantic = mask[:, :, 0] == source_id
        for instance_id in np.unique(instances[semantic]).tolist():
            region = semantic & (instances == instance_id)
            ys, xs = np.where(region)
            if len(xs) < MIN_PIXELS:
                continue
            if source_id in (24, 28) and instance_id == 0:
                raise AmbiguousInstanceError(f"class={source_id}, instance_id=0, pixels={len(xs)}")
            boxes.append(dict(class_id=class_id, source_id=source_id,
                              instance_id=instance_id,
                              xyxy=[int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1],
                              pixels=len(xs)))
    return boxes


def yolo_lines(mask, boxes=None):
    h, w = mask.shape[:2]
    if boxes is None:
        boxes = mask_boxes(mask)
    return [f"{b['class_id']} {(b['xyxy'][0]+b['xyxy'][2])/2/w:.8f} "
            f"{(b['xyxy'][1]+b['xyxy'][3])/2/h:.8f} "
            f"{(b['xyxy'][2]-b['xyxy'][0])/w:.8f} {(b['xyxy'][3]-b['xyxy'][1])/h:.8f}"
            for b in boxes]
