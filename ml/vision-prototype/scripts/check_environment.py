"""CUDA aygıtını görmekle yetinmez: GPU'da matris çarpımını doğrular."""
import platform
import subprocess
import sys
from datetime import datetime, timezone

from common import ROOT, versions, write_json


def main():
    import torch
    import torchvision
    import cv2
    from transformers import AutoImageProcessor, AutoModelForDepthEstimation

    report = {
        "checked_at_utc": datetime.now(timezone.utc).isoformat(),
        "python": sys.version,
        "python_executable": sys.executable,
        "platform": platform.platform(),
        "versions": versions(),
        "torch_cuda_runtime": torch.version.cuda,
        "cuda_available": torch.cuda.is_available(),
        "passed": False,
    }
    try:
        if not report["cuda_available"]:
            raise RuntimeError("CUDA kullanilamiyor; CPU'ya sessizce gecilmeyecek.")
        properties = torch.cuda.get_device_properties(0)
        report.update(gpu_name=properties.name, gpu_memory_bytes=properties.total_memory,
                      compute_capability=list(torch.cuda.get_device_capability(0)))
        torch.manual_seed(42)
        a = torch.rand(256, 256)
        b = torch.rand(256, 256)
        with torch.inference_mode():
            actual = a.cuda() @ b.cuda()
            torch.cuda.synchronize()
        torch.testing.assert_close(actual.cpu(), a @ b, rtol=1e-4, atol=1e-4)
        report["tensor_device"] = str(actual.device)
        report["cuda_matmul_matches_cpu"] = True
        # YOLO'nun NMS kullanan yolları için derlenmiş torchvision CUDA işlemi.
        boxes = torch.tensor([[0., 0., 10., 10.], [1., 1., 9., 9.]], device="cuda")
        kept = torchvision.ops.nms(boxes, torch.tensor([0.9, 0.8], device="cuda"), 0.5)
        assert kept.cpu().tolist() == [0]
        report["torchvision_cuda_nms_passed"] = True
        driver = subprocess.run(
            ["nvidia-smi", "--query-gpu=name,driver_version,memory.total", "--format=csv,noheader"],
            capture_output=True, text=True, check=True, timeout=15,
        )
        report["nvidia_smi"] = driver.stdout.strip()
        report["passed"] = True
    except Exception as error:
        report["error"] = str(error)
    write_json(ROOT / "reports" / "environment.json", report)
    print(f"Python: {platform.python_version()} | PyTorch: {torch.__version__} | CUDA: {torch.version.cuda}")
    print(f"GPU: {report.get('gpu_name', 'yok')} | Test: {'PASS' if report['passed'] else 'FAIL'}")
    print("Rapor: reports/environment.json")
    if not report["passed"]:
        print(report.get("error", "Bilinmeyen hata"), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
