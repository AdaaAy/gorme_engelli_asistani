import importlib.util
from pathlib import Path
import sys
import unittest

HAS_ROD_DEPENDENCIES = all(importlib.util.find_spec(name) is not None for name in ('PIL', 'yaml'))
if HAS_ROD_DEPENDENCIES:
    sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
    from prepare_rod import group_name, read_labels
    from merge_rod import rod_labels


@unittest.skipUnless(HAS_ROD_DEPENDENCIES, 'ROD review dependencies not installed')
class RodPreparationTest(unittest.TestCase):
    def test_polygon_and_box_geometry_are_preserved(self):
        polygon, box = read_labels(b'11 0.2 0.2 0.5 0.2 0.5 0.6 0.2 0.6\n4 0.5 0.5 0.4 0.4\n')
        self.assertEqual(polygon['source_geometry'], 'polygon')
        self.assertEqual(len(polygon['source_coordinates']), 8)
        for actual, expected in zip(polygon['box'], (0.35, 0.4, 0.3, 0.4)):
            self.assertAlmostEqual(actual, expected)
        self.assertEqual(box['source_geometry'], 'bbox')

    def test_small_boundary_drift_is_clipped(self):
        box = read_labels(b'13 0.5 0.5 1.001 1\n')[0]
        self.assertTrue(box['clipped'])
        self.assertEqual(box['box'], (0.5, 0.5, 1, 1))
        with self.assertRaises(ValueError):
            read_labels(b'13 0.5 0.5 1.3 1\n')

    def test_manhole_requires_visible_state_confirmation(self):
        record = {'boxes': [{'name': 'Manhole', 'box': (0.5, 0.5, 0.4, 0.4)}]}
        self.assertIsNone(rod_labels(record, {}, ['open manhole']))
        self.assertEqual(rod_labels(record, {'Manhole': 'closed_negative'}, ['open manhole']), b'')
        self.assertEqual(rod_labels(record, {'Manhole': 'open'}, ['open manhole']),
                         b'0 0.50000000 0.50000000 0.40000000 0.40000000\n')

    def test_stair_steps_merge_only_when_reviewed(self):
        record = {'boxes': [{'name': 'Stairs', 'box': (0.5, 0.3, 0.4, 0.2)},
                            {'name': 'Stairs', 'box': (0.5, 0.5, 0.6, 0.2)}]}
        merged = rod_labels(record, {'Stairs': 'merge_flight'}, ['stairs']).decode().splitlines()
        separate = rod_labels(record, {'Stairs': 'accept'}, ['stairs']).decode().splitlines()
        self.assertEqual(merged, ['0 0.50000000 0.40000000 0.60000000 0.40000000'])
        self.assertEqual(len(separate), 2)

    def test_roboflow_augmentation_groups_keep_original_stem(self):
        self.assertEqual(group_name('000000001053_jpg.rf.abc123'), group_name('000000001053.jpg'))


if __name__ == '__main__':
    unittest.main()
