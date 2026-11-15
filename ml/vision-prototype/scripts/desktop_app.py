"""Yerel Tkinter arayüzü. Çıkarım bir iş parçacığında, arayüz ana iş parçacığında çalışır."""
import logging
import os
import queue
import subprocess
import sys
import threading
import tkinter as tk
from collections import Counter
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

from PIL import Image, ImageTk

from common import ROOT

BG = "#eef2f6"
INK = "#172b42"
MUTED = "#52657b"
BLUE = "#1769df"
NAVY = "#102b45"


class Preview(ttk.Frame):
    def __init__(self, parent, title, subtitle):
        super().__init__(parent, style="Card.TFrame", padding=14)
        ttk.Label(self, text=title, style="CardTitle.TLabel").pack(anchor="w")
        ttk.Label(self, text=subtitle, style="CardMuted.TLabel", wraplength=240).pack(anchor="w", pady=(4, 12))
        self.canvas = tk.Canvas(self, bg="#f3f6fa", highlightthickness=0, cursor="arrow")
        self.canvas.pack(fill="both", expand=True)
        self.image = None
        self.photo = None
        self.bounds = None
        self.placeholder = "Dosya seçtiğinde\nburada görünecek."
        self.canvas.bind("<Configure>", lambda _: self.redraw())

    def show(self, image=None, placeholder=None):
        self.image = image
        if placeholder:
            self.placeholder = placeholder
        self.redraw()

    def redraw(self):
        width, height = self.canvas.winfo_width(), self.canvas.winfo_height()
        if width < 2 or height < 2:
            return
        self.canvas.delete("all")
        self.bounds = None
        if self.image is None:
            self.canvas.create_text(width / 2, height / 2, text=self.placeholder, fill=MUTED,
                                    font=("Segoe UI", 11), justify="center", width=max(60, width - 28))
            return
        scale = min(width / self.image.width, height / self.image.height)
        image = self.image.resize((max(1, round(self.image.width * scale)),
                                   max(1, round(self.image.height * scale))), Image.Resampling.LANCZOS)
        self.photo = ImageTk.PhotoImage(image)
        x, y = (width - image.width) / 2, (height - image.height) / 2
        self.canvas.create_image(x, y, image=self.photo, anchor="nw")
        self.bounds = (x, y, image.width, image.height)


class AssistantApp:
    def __init__(self, root):
        self.root = root
        root.title("Görme Asistanı | Fotoğraf ve Video")
        self.dpi = root.winfo_fpixels("1i") / 96
        width = min(round(1280 * self.dpi), root.winfo_screenwidth() - 60)
        height = min(round(820 * self.dpi), root.winfo_screenheight() - 90)
        root.geometry(f"{width}x{height}+20+20")
        root.minsize(min(width, round(1040 * self.dpi)), min(height, round(700 * self.dpi)))
        root.configure(bg=BG)
        self.events = queue.Queue(maxsize=12)
        self.cancel = threading.Event()
        self.busy = False
        self.closing = False
        self.pending_close = False
        self.path = None
        self.output = None
        self.raw_depth = None
        self.installation = None
        self.mode = tk.StringVar(value="both")
        self.confidence = tk.DoubleVar(value=0.25)
        self.save_raw = tk.BooleanVar(value=False)
        self.status = tk.StringVar(value="Modeller kontrol ediliyor…")
        self.filename = tk.StringVar(value="Henüz dosya seçilmedi")
        self.fileinfo = tk.StringVar(value="Fotoğraf veya video seçerek başla.")
        self.device = tk.StringVar(value="Bilgisayar hazırlanıyor…")
        self.yolo_status = tk.StringVar(value="YOLO26n · kontrol ediliyor")
        self.depth_status = tk.StringVar(value="Depth Anything · kontrol ediliyor")
        self.summary = tk.StringVar(value="1. Dosyanı seç.   2. Ne görmek istediğini seç.   3. İncelemeyi başlat.")
        self.depth_value = tk.StringVar(value="Derinlik sonucunda bir noktaya tıklayarak tahmini metre değerini görebilirsin.")
        self.configure_styles()
        self.build()
        root.protocol("WM_DELETE_WINDOW", self.close)
        root.report_callback_exception = self.callback_error
        self.root.after(100, self.poll)
        threading.Thread(target=self.boot, daemon=True).start()

    def configure_styles(self):
        style = ttk.Style()
        style.theme_use("clam")
        style.configure(".", font=("Segoe UI", 10), foreground=INK)
        style.configure("TFrame", background=BG)
        style.configure("TLabel", background=BG)
        style.configure("Card.TFrame", background="white")
        style.configure("CardTitle.TLabel", background="white", font=("Segoe UI", 12, "bold"))
        style.configure("CardMuted.TLabel", background="white", foreground=MUTED, font=("Segoe UI", 9))
        style.configure("Card.TLabel", background="white")
        style.configure("Section.TLabel", background="white", font=("Segoe UI", 11, "bold"))
        style.configure("TRadiobutton", background="white", padding=(0, 4))
        style.configure("TCheckbutton", background="white", font=("Segoe UI", 9))
        style.configure("TButton", padding=(12, 9), background="#e8eef7", borderwidth=0)
        style.map("TButton", background=[("active", "#dbe7f8")])
        style.configure("Primary.TButton", background=BLUE, foreground="white", font=("Segoe UI", 11, "bold"))
        style.map("Primary.TButton", background=[("disabled", "#b9c9dd"), ("active", "#1253af")],
                  foreground=[("disabled", "#f5f7fa")])
        style.configure("Horizontal.TProgressbar", troughcolor="#e1e8f0", background=BLUE, borderwidth=0)
        style.configure("Horizontal.TScale", background="white", troughcolor="#e8eef7")

    def build(self):
        header = tk.Frame(self.root, bg=NAVY, padx=26, pady=18)
        header.pack(fill="x")
        self.compare_button = ttk.Button(header, text="Modelleri karşılaştır…", command=self.open_comparison)
        self.compare_button.pack(side="right", padx=(12, 0))
        tk.Label(header, text="Görme Asistanı", font=("Segoe UI", 23, "bold"), fg="white", bg=NAVY).pack(anchor="w")
        tk.Label(header, text="Fotoğrafını veya videonu seç; yapay zekânın ne gördüğünü incele.",
                 font=("Segoe UI", 11), fg="#c5d6e8", bg=NAVY).pack(anchor="w", pady=(3, 0))
        body = ttk.Frame(self.root, padding=18)
        body.pack(fill="both", expand=True)
        body.columnconfigure(1, weight=1)
        body.rowconfigure(0, weight=1)
        side = ttk.Frame(body, style="Card.TFrame", padding=18, width=round(290 * self.dpi))
        side.grid(row=0, column=0, sticky="ns", padx=(0, 16))
        side.grid_propagate(False)
        side.columnconfigure(0, weight=1)
        ttk.Label(side, text="1  Dosyanı ekle", style="Section.TLabel").grid(row=0, sticky="w")
        self.pick_button = ttk.Button(side, text="Fotoğraf / video seç", command=self.choose)
        self.pick_button.grid(row=1, sticky="ew", pady=(10, 6))
        self.sample_button = ttk.Button(side, text="Örnek fotoğrafla dene", command=lambda: self.select_path(ROOT / "data/images/bus.jpg"))
        self.sample_button.grid(row=2, sticky="ew")
        ttk.Label(side, textvariable=self.filename, style="Card.TLabel", wraplength=240).grid(row=3, sticky="w", pady=(10, 3))
        ttk.Label(side, textvariable=self.fileinfo, style="CardMuted.TLabel", wraplength=240).grid(row=4, sticky="w")
        ttk.Separator(side).grid(row=5, sticky="ew", pady=16)
        ttk.Label(side, text="2  Ne görmek istiyorsun?", style="Section.TLabel").grid(row=6, sticky="w")
        self.radios = []
        for row, label, value in [(7, "Nesneleri bul · YOLO26n", "yolo"), (8, "Derinliği göster · Depth Anything", "depth"),
                                  (9, "İkisini ayrı ayrı göster", "both")]:
            button = ttk.Radiobutton(side, text=label, variable=self.mode, value=value)
            button.grid(row=row, sticky="w", pady=(5 if row == 7 else 0, 0))
            self.radios.append(button)
        ttk.Label(side, text="YOLO nesneleri kutularla gösterir.\nDepth Anything uzaklığı tahmin eder.",
                  style="CardMuted.TLabel", wraplength=240).grid(row=10, sticky="w", pady=(8, 10))
        self.options_button = ttk.Button(side, text="İsteğe bağlı ayarlar…", command=self.options)
        self.options_button.grid(row=11, sticky="ew")
        ttk.Separator(side).grid(row=16, sticky="ew", pady=14)
        self.start_button = ttk.Button(side, text="3  İncelemeyi başlat", style="Primary.TButton", command=self.start, state="disabled")
        self.start_button.grid(row=17, sticky="ew")
        self.stop_button = ttk.Button(side, text="Durdur", command=self.stop, state="disabled")
        self.stop_button.grid(row=18, sticky="ew", pady=(6, 0))
        side.rowconfigure(19, weight=1)
        ttk.Label(side, textvariable=self.yolo_status, style="CardMuted.TLabel", wraplength=240).grid(row=20, sticky="w", pady=(12, 4))
        ttk.Label(side, textvariable=self.depth_status, style="CardMuted.TLabel", wraplength=240).grid(row=21, sticky="w")
        self.repair_button = ttk.Button(side, text="Model dosyalarını onar", command=self.repair)
        self.repair_button.grid(row=22, sticky="ew", pady=(8, 0))
        main = ttk.Frame(body)
        main.grid(row=0, column=1, sticky="nsew")
        ttk.Label(main, textvariable=self.device, foreground=MUTED).pack(anchor="w", pady=(0, 10))
        previews = ttk.Frame(main)
        previews.pack(fill="both", expand=True)
        previews.rowconfigure(0, weight=1)
        self.views = {}
        for col, (name, title, subtitle) in enumerate([
            ("original", "Seçtiğin görüntü", "Fotoğraf veya videonun geçerli karesi"),
            ("yolo", "Bulunan nesneler", "YOLO26n · kutular ve nesne adları"),
            ("depth", "Tahmini derinlik", "Depth Anything · mavi yakın, kırmızı uzak")]):
            previews.columnconfigure(col, weight=1, uniform="preview")
            view = Preview(previews, title, subtitle)
            view.grid(row=0, column=col, sticky="nsew", padx=(0, 10 if col < 2 else 0))
            self.views[name] = view
        self.views["depth"].canvas.configure(cursor="crosshair")
        self.views["depth"].canvas.bind("<Button-1>", self.inspect_depth)
        details = ttk.Frame(main, style="Card.TFrame", padding=16)
        details.pack(fill="x", pady=(14, 0))
        ttk.Label(details, text="Sonuç", style="CardTitle.TLabel").pack(anchor="w")
        self.summary_label = ttk.Label(details, textvariable=self.summary, style="Card.TLabel", wraplength=760)
        self.summary_label.pack(anchor="w", pady=(6, 5))
        self.depth_label = ttk.Label(details, textvariable=self.depth_value, style="CardMuted.TLabel", wraplength=760)
        self.depth_label.pack(anchor="w", pady=(0, 8))
        actions = ttk.Frame(details, style="Card.TFrame")
        actions.pack(fill="x")
        self.open_button = ttk.Button(actions, text="Sonuç klasörünü aç", command=self.open_output, state="disabled")
        self.open_button.pack(side="left")
        self.play_yolo = ttk.Button(actions, text="Nesne videosunu aç", command=lambda: self.open_video("yolo"), state="disabled")
        self.play_yolo.pack(side="left", padx=8)
        self.play_depth = ttk.Button(actions, text="Derinlik videosunu aç", command=lambda: self.open_video("depth"), state="disabled")
        self.play_depth.pack(side="left")
        ttk.Label(main, text="Videoların tüm kareleri işlenir; sonuçlar sessizdir ve en fazla 960 piksel uzun kenarla kaydedilir.\n"
                  "Derinlik renkleri 0–80 m ölçeğini gösterir. Bunlar tahmindir; güvenli geçiş kararı verilmez.",
                  foreground=MUTED, font=("Segoe UI", 9), wraplength=800).pack(anchor="w", pady=(12, 0))
        bottom = ttk.Frame(self.root, padding=(20, 0, 20, 15))
        bottom.pack(fill="x")
        ttk.Label(bottom, textvariable=self.status).pack(anchor="w", pady=(0, 7))
        self.progress = ttk.Progressbar(bottom, maximum=100)
        self.progress.pack(fill="x")
        # Tk yazı boyutlarını ekran ölçeğine uyarlar; sabit piksel genişliklerini de uyarla.
        def scale_wraps(widget):
            if isinstance(widget, ttk.Label) and "wraplength" in widget.keys():
                value = widget.cget("wraplength")
                if value:
                    widget.configure(wraplength=round(float(value) * self.dpi))
            for child in widget.winfo_children():
                scale_wraps(child)
        scale_wraps(body)

    def options(self):
        dialog = tk.Toplevel(self.root)
        dialog.title("İsteğe bağlı ayarlar")
        dialog.transient(self.root)
        dialog.resizable(False, False)
        panel = ttk.Frame(dialog, style="Card.TFrame", padding=24)
        panel.pack(fill="both", expand=True)
        threshold = tk.StringVar(value=f"Nesne gösterme eşiği: {self.confidence.get():.2f}")
        ttk.Label(panel, textvariable=threshold, style="CardTitle.TLabel").pack(anchor="w")
        ttk.Scale(panel, from_=0.1, to=0.9, variable=self.confidence, length=round(320 * self.dpi),
                  command=lambda v: threshold.set(f"Nesne gösterme eşiği: {float(v):.2f}")).pack(fill="x", pady=10)
        ttk.Label(panel, text="Artırırsan daha az kutu gösterilir. Başlangıç değeri: 0.25.", style="CardMuted.TLabel").pack(anchor="w")
        ttk.Checkbutton(panel, text="Videodaki ham derinlik sayılarını da kaydet", variable=self.save_raw).pack(anchor="w", pady=(22, 6))
        ttk.Label(panel, text="Uzun videolarda çok yer kaplar. Fotoğraflarda her zaman kaydedilir.", style="CardMuted.TLabel").pack(anchor="w")
        ttk.Button(panel, text="Tamam", command=dialog.destroy, style="Primary.TButton").pack(anchor="e", pady=(22, 0))
        dialog.grab_set()

    def emit(self, event):
        while not self.closing:
            try:
                self.events.put(event, timeout=0.1)
                return
            except queue.Full:
                if event["type"] == "preview":
                    return  # UI yavaşsa eski kareleri RAM'de biriktirme.

    def boot(self):
        try:
            from media_runner import check_installation
            self.emit({"type": "installation", "value": check_installation()})
        except Exception as error:
            logging.exception("Başlangıç kontrolü")
            self.emit({"type": "error", "message": f"Ortam kontrolü tamamlanamadı: {error}"})

    def choose(self):
        path = filedialog.askopenfilename(title="Fotoğraf veya video seç", initialdir=str(ROOT / "data/images"),
            filetypes=[("Fotoğraf ve video", "*.jpg *.jpeg *.png *.bmp *.webp *.tif *.tiff *.mp4 *.avi *.mov *.mkv *.m4v *.webm"),
                       ("Tüm dosyalar", "*.*")])
        if path:
            self.select_path(Path(path))

    def select_path(self, path):
        if self.busy:
            return
        self.set_busy(True)
        self.status.set("Dosyanın ön izlemesi hazırlanıyor…")
        def load():
            try:
                from media_runner import preview_file
                image, description = preview_file(path)
                self.emit({"type": "selected", "path": Path(path), "image": image, "description": description})
            except Exception as error:
                self.emit({"type": "error", "message": str(error)})
        threading.Thread(target=load, daemon=True).start()

    def set_busy(self, busy):
        self.busy = busy
        state = "disabled" if busy else "normal"
        for widget in [self.pick_button, self.sample_button, self.options_button, self.repair_button, self.compare_button, *self.radios]:
            widget.configure(state=state)
        self.start_button.configure(state="normal" if not busy and self.path and self.installation else "disabled")
        self.stop_button.configure(state="normal" if busy else "disabled")

    def open_comparison(self):
        subprocess.Popen([str(ROOT / '.venv/Scripts/pythonw.exe'), str(ROOT / 'scripts/comparison_app.py')],
                         cwd=ROOT, creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))

    def start(self):
        if self.busy or self.path is None or self.installation is None:
            return
        names = ["yolo", "depth"] if self.mode.get() == "both" else [self.mode.get()]
        if any(not self.installation[name] for name in names):
            messagebox.showerror("Model dosyası eksik", "Seçilen modelin dosyaları eksik veya bozuk. 'Model dosyalarını onar' düğmesini kullan.")
            return
        self.cancel.clear()
        self.output = None
        self.raw_depth = None
        self.open_button.configure(state="disabled")
        self.play_yolo.configure(state="disabled")
        self.play_depth.configure(state="disabled")
        self.depth_value.set("Derinlik sonucunda bir noktaya tıklayabilirsin.")
        for name in ("yolo", "depth"):
            self.views[name].show(None, "Model hazırlanıyor…" if name in names else "Bu model seçilmedi.")
        self.summary.set("Modeller açılıyor. İlk çalıştırma biraz daha uzun sürebilir.")
        self.status.set("İşlem başlatılıyor…")
        self.progress.configure(mode="indeterminate")
        self.progress.start(15)
        self.set_busy(True)
        # Tk değişkenlerini worker başlamadan oku.
        args = (self.path, names, float(self.confidence.get()), bool(self.save_raw.get()), self.installation["device"])
        def work():
            try:
                from media_runner import run_media
                output, report = run_media(*args, self.emit, self.cancel)
                self.emit({"type": "done", "output": output, "report": report})
            except Exception as error:
                logging.exception("Medya işleme")
                self.emit({"type": "error", "message": str(error)})
        threading.Thread(target=work, daemon=True).start()

    def repair(self):
        if self.busy:
            return
        self.set_busy(True)
        self.status.set("Model dosyaları doğrulanıyor; eksik olanlar indiriliyor (en fazla yaklaşık 105 MB)…")
        self.stop_button.configure(state="disabled")
        def work():
            try:
                executable = Path(sys.executable).with_name("python.exe")
                result = subprocess.run([str(executable), str(ROOT / "scripts/prepare_models.py")], cwd=ROOT,
                                        capture_output=True, text=True, encoding="utf-8", timeout=600,
                                        creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0)
                if result.returncode:
                    raise RuntimeError(result.stderr.strip() or result.stdout[-1200:])
                self.emit({"type": "repair_finished"})
                self.boot()
            except Exception as error:
                self.emit({"type": "error", "message": f"Model dosyaları hazırlanamadı: {error}"})
        threading.Thread(target=work, daemon=True).start()

    def stop(self):
        self.cancel.set()
        self.stop_button.configure(state="disabled")
        self.status.set("Durduruluyor; geçerli model işleminin bitmesi bekleniyor…")

    def poll(self):
        if self.closing:
            return
        try:
            for _ in range(20):
                self.handle(self.events.get_nowait())
        except queue.Empty:
            pass
        if not self.closing:
            self.root.after(70, self.poll)

    def handle(self, event):
        kind = event["type"]
        if kind == "installation":
            self.installation = event["value"]
            self.yolo_status.set("YOLO26n · " + ("kurulu" if self.installation["yolo"] else "dosya eksik / bozuk"))
            self.depth_status.set("Depth Anything · " + ("kurulu" if self.installation["depth"] else "dosya eksik / bozuk"))
            self.device.set("Çalışan aygıt: " + self.installation["device_name"])
            if not self.busy:
                self.status.set("Hazır. Bir fotoğraf veya video seç.")
                self.set_busy(False)
        elif kind == "selected":
            self.path = event["path"]
            self.filename.set(self.path.name)
            self.fileinfo.set(event["description"])
            self.views["original"].show(event["image"])
            self.raw_depth = None
            self.output = None
            for name in ("yolo", "depth"):
                self.views[name].show(None, "İncelemeyi başlattığında\nburada görünecek.")
            self.open_button.configure(state="disabled")
            self.play_yolo.configure(state="disabled")
            self.play_depth.configure(state="disabled")
            self.summary.set("Dosyan hazır. Model seçimini yapıp ‘İncelemeyi başlat’ düğmesine bas.")
            self.depth_value.set("Derinlik sonucunda bir noktaya tıklayarak tahmini metre değerini görebilirsin.")
            self.status.set("Dosya seçildi.")
            self.set_busy(False)
        elif kind == "status":
            self.status.set(event["message"])
        elif kind == "preview":
            self.views["original"].show(event["original"])
            for name, image in event["visuals"].items():
                self.views[name].show(image)
            self.raw_depth = event["raw_depth"]
            parts = []
            if "yolo" in event["data"]:
                counts = Counter(item["label"] for item in event["data"]["yolo"]["detections"])
                parts.append("Bulunanlar: " + (", ".join(f"{count} {label.lower()}" for label, count in counts.items()) or "Bu karede seçilen eşik üstünde nesne bulunamadı."))
            if "depth" in event["data"]:
                parts.append(f"Görüntünün ortasındaki tahmini derinlik: {event['data']['depth']['center_m']:.2f} m.")
            self.summary.set("\n".join(parts))
            if event["progress"] is not None:
                self.progress.stop()
                self.progress.configure(mode="determinate", value=event["progress"])
            self.status.set(event["message"])
        elif kind == "done":
            self.progress.stop()
            self.output = event["output"]
            report = event["report"]
            state = report["status"]
            message = {"complete": "Tamamlandı. Sonuçlar kaydedildi.", "cancelled": "Durduruldu. Tamamlanan kareler kaydedildi.",
                       "incomplete": "Video erken sona erdi; okunabilen kareler kaydedildi."}[state]
            self.status.set(message)
            self.progress.configure(mode="determinate", value=100 if state == "complete" else 0)
            self.open_button.configure(state="normal")
            self.play_yolo.configure(state="normal" if (self.output / "yolo.mp4").exists() and report["processed_frames"] else "disabled")
            self.play_depth.configure(state="normal" if (self.output / "depth.mp4").exists() and report["processed_frames"] else "disabled")
            self.set_busy(False)
        elif kind == "repair_finished":
            self.set_busy(False)
            self.status.set("Model dosyaları hazır. Ortam tekrar kontrol ediliyor…")
        elif kind == "error":
            self.progress.stop()
            self.set_busy(False)
            self.status.set("İşlem tamamlanamadı. Hata ayrıntısı gösterildi.")
            if not self.pending_close:
                messagebox.showerror("İşlem tamamlanamadı", event["message"])
        if self.pending_close and not self.busy:
            self.closing = True
            self.root.destroy()

    def inspect_depth(self, event):
        bounds = self.views["depth"].bounds
        if self.raw_depth is None or bounds is None:
            return
        left, top, width, height = bounds
        if not (left <= event.x < left + width and top <= event.y < top + height):
            return
        h, w = self.raw_depth.shape
        x, y = int((event.x - left) / width * w), int((event.y - top) / height * h)
        self.depth_value.set(f"Seçtiğin nokta ({x}, {y}): yaklaşık {float(self.raw_depth[y, x]):.2f} metre derinlik. Bu bir model tahminidir.")

    def open_output(self):
        if self.output:
            os.startfile(self.output)

    def open_video(self, name):
        if self.output and (self.output / f"{name}.mp4").exists():
            os.startfile(self.output / f"{name}.mp4")

    def callback_error(self, exc_type, error, traceback):
        logging.error("Arayüz hatası", exc_info=(exc_type, error, traceback))
        messagebox.showerror("Arayüz hatası", f"{error}\nAyrıntı: reports/arayuz.log")

    def close(self):
        if self.busy:
            self.pending_close = True
            self.stop()
            self.status.set("İşlem durdurulup dosyalar kapatılıyor…")
        else:
            self.closing = True
            self.root.destroy()


def main():
    (ROOT / "reports").mkdir(exist_ok=True)
    logging.basicConfig(filename=ROOT / "reports/arayuz.log", encoding="utf-8", level=logging.INFO,
                        format="%(asctime)s %(levelname)s %(message)s")
    # Windows'ta ekran ölçeklemesine uygun yazı/görüntü boyutları.
    if os.name == "nt":
        try:
            import ctypes
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except (AttributeError, OSError):
            pass
    root = tk.Tk()
    AssistantApp(root)
    root.mainloop()


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        logging.exception("Arayüz açılışı başarısız")
        messagebox.showerror("Görme Asistanı açılamadı", f"{error}\nAyrıntı: reports/arayuz.log\nBaslat.cmd ile tekrar deneyebilirsin.")
        raise
