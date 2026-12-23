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
        # Group coordinates once instead of scanning the full frame per instance.
        # This preserves instance IDs, ordering and exact extrema at full resolution.
        ys, xs = np.where(semantic)
        if not len(xs):
            continue
        values = instances[ys, xs]
        order = np.argsort(values, kind="stable")
        ids, starts, counts = np.unique(values[order], return_index=True, return_counts=True)
        x_min = np.minimum.reduceat(xs[order], starts)
        x_max = np.maximum.reduceat(xs[order], starts)
        y_min = np.minimum.reduceat(ys[order], starts)
        y_max = np.maximum.reduceat(ys[order], starts)
        for n, instance_id in enumerate(ids.tolist()):
            pixels = int(counts[n])
            if pixels < MIN_PIXELS:
                continue
            if source_id in (24, 28) and instance_id == 0:
                raise AmbiguousInstanceError(f"class={source_id}, instance_id=0, pixels={pixels}")
            boxes.append(dict(class_id=class_id, source_id=source_id,
                              instance_id=instance_id,
                              xyxy=[int(x_min[n]), int(y_min[n]), int(x_max[n]) + 1, int(y_max[n]) + 1],
                              pixels=pixels))
    return boxes


def yolo_lines(mask, boxes=None):
    h, w = mask.shape[:2]
    if boxes is None:
        boxes = mask_boxes(mask)
    return [f"{b['class_id']} {(b['xyxy'][0]+b['xyxy'][2])/2/w:.8f} "
            f"{(b['xyxy'][1]+b['xyxy'][3])/2/h:.8f} "
            f"{(b['xyxy'][2]-b['xyxy'][0])/w:.8f} {(b['xyxy'][3]-b['xyxy'][1])/h:.8f}"
            for b in boxes]
