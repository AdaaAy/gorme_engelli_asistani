"""Local model comparison workbench, launched with the original desktop venv."""
import argparse
import logging
import os
import queue
import threading
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk, font as tkfont
from PIL import Image
from common import ROOT
from comparison_catalog import CATALOG, DEFAULT_MODELS, status
from comparison_runner import run_comparison, read_json
from comparison_worker import atomic_json
from desktop_app import Preview, AssistantApp, NAVY, BG

TASKS = {'detection': 'Nesne', 'segmentation': 'Zemin', 'depth': 'Mesafe'}
STATES = {'complete': 'Tamamlandı', 'partial': 'Kısmen tamamlandı', 'cancelled': 'Durduruldu', 'error': 'Hata', 'running': 'Çalışıyor'}


class ComparisonApp:
    def __init__(self, root, report=None):
        self.root = root
        root.title('Görme Asistanı | Model Karşılaştırma')
        scale = root.winfo_fpixels('1i') / 96
        w, h = min(round(1400 * scale), root.winfo_screenwidth() - 70), min(round(900 * scale), root.winfo_screenheight() - 100)
        root.geometry(f'{w}x{h}+20+20')
        root.minsize(min(w, 1120), min(h, 740))
        root.configure(bg=BG)
        AssistantApp.configure_styles(self)
        style = ttk.Style()
        style.configure('Treeview', rowheight=tkfont.Font(root=root, family='Segoe UI', size=10).metrics('linespace') + 8)
        style.configure('TCheckbutton', font=('Segoe UI', 11), padding=(0, 3))
        self.files, self.events = [], queue.Queue()
        self.cancel = threading.Event()
        self.busy = self.closing = False
        self.run = self.manifest = None
        self.frames = []
        self.controls = []
        self.availability = status()
        self.selected = {k: tk.BooleanVar(value=k in DEFAULT_MODELS and self.availability[k]) for k in CATALOG}
        self.threshold = tk.StringVar(value='0.25')
        self.repeats = tk.StringVar(value='3')
        self.interval = tk.StringVar(value='1')
        self.max_frames = tk.StringVar(value='30')
        self.status = tk.StringVar(value='Fotoğraf / video ekle, modelleri seç ve karşılaştırmayı başlat.')
        self.selection_text = tk.StringVar(value='Henüz dosya eklenmedi.')
        self.a = tk.StringVar()
        self.b = tk.StringVar()
        self.info = [tk.StringVar(value='') for _ in range(3)]
        self.results = [None, None, None]
        self.build()
        root.protocol('WM_DELETE_WINDOW', self.close)
        root.after(100, self.poll)
        if report:
            self.load_run(Path(report))

    def button(self, parent, text, command, **kwargs):
        widget = ttk.Button(parent, text=text, command=command, **kwargs)
        self.controls.append(widget)
        return widget

    def build(self):
        header = tk.Frame(self.root, bg=NAVY, padx=22, pady=13)
        header.pack(fill='x')
        tk.Label(header, text='Model Karşılaştırma', font=('Segoe UI', 22, 'bold'), fg='white', bg=NAVY).pack(anchor='w')
        tk.Label(header, text='Aynı görüntü · farklı modeller · kaydedilen sonuçlar', font=('Segoe UI', 11), fg='#c5d6e8', bg=NAVY).pack(anchor='w')
        footer = ttk.Frame(self.root, padding=(18, 10))
        footer.pack(side='bottom', fill='x')
        ttk.Label(footer, textvariable=self.status, wraplength=1400).pack(anchor='w')
        self.progress = ttk.Progressbar(footer, mode='indeterminate')
        self.progress.pack(fill='x', pady=(7, 0))
        self.tabs = ttk.Notebook(self.root)
        self.tabs.pack(fill='both', expand=True, padx=18, pady=12)
        setup = ttk.Frame(self.tabs, padding=18)
        review = ttk.Frame(self.tabs, padding=12)
        self.tabs.add(setup, text='  1. Dosyalar ve modeller  ')
        self.tabs.add(review, text='  2. Sonuçları karşılaştır  ')
        setup.columnconfigure(0, weight=1)
        setup.columnconfigure(1, weight=1)
        setup.rowconfigure(0, weight=1)
        left = ttk.Frame(setup, style='Card.TFrame', padding=18)
        left.grid(row=0, column=0, sticky='nsew', padx=(0, 12))
        ttk.Label(left, text='1  Fotoğraf veya video ekle', style='CardTitle.TLabel').pack(anchor='w')
        bar = ttk.Frame(left, style='Card.TFrame')
        bar.pack(fill='x', pady=12)
        self.button(bar, 'Dosya ekle…', self.pick_files).pack(side='left', padx=(0, 6))
        self.button(bar, 'Klasör ekle…', self.pick_folder).pack(side='left')
        self.filelist = tk.Listbox(left, height=9, font=('Segoe UI', 10), selectmode='extended', relief='flat', bg='#f1f5fa')
        self.filelist.pack(fill='both', expand=True)
        ttk.Label(left, textvariable=self.selection_text, style='CardMuted.TLabel').pack(anchor='w', pady=8)
        actions = ttk.Frame(left, style='Card.TFrame')
        actions.pack(fill='x')
        self.button(actions, 'Seçilenleri çıkar', self.remove_files).pack(side='left', padx=(0, 6))
        self.button(actions, 'Örnek fotoğraf ekle', lambda: self.add_files([ROOT / 'data/images/bus.jpg'])).pack(side='left')
        ttk.Label(left, text='JPG, PNG, WEBP, MP4, MOV… Birden fazla dosya ekleyebilirsin.\nVideoların seçilen kareleri karşılaştırılır; ses işlenmez.', style='CardMuted.TLabel', wraplength=480).pack(anchor='w', pady=(14, 0))
        right = ttk.Frame(setup, style='Card.TFrame', padding=18)
        right.grid(row=0, column=1, sticky='nsew')
        ttk.Label(right, text='2  Karşılaştırılacak modeller', style='CardTitle.TLabel').pack(anchor='w', pady=(0, 10))
        for key, model in CATALOG.items():
            text = model['name'] + ('' if self.availability[key] else ' · KURULU DEĞİL')
            check = ttk.Checkbutton(right, text=text, variable=self.selected[key])
            check.pack(anchor='w', pady=5)
            if not self.availability[key]:
                check.configure(state='disabled')
            else:
                self.controls.append(check)
        ttk.Label(right, text='İlk dört model nesneleri kutular. Sonraki ikisi yol/kaldırım gibi alanları boyar. Son model yaklaşık derinlik üretir.', style='CardMuted.TLabel', wraplength=480).pack(anchor='w', pady=12)
        self.button(right, 'Süre ve video ayarları…', self.options).pack(anchor='w')
        bottom = ttk.Frame(setup)
        bottom.grid(row=1, column=0, columnspan=2, sticky='ew', pady=(16, 0))
        self.start_button = self.button(bottom, '3  Karşılaştırmayı başlat', self.start, style='Primary.TButton')
        self.start_button.pack(side='left')
        self.stop_button = ttk.Button(bottom, text='Durdur', command=self.stop, state='disabled')
        self.stop_button.pack(side='left', padx=8)
        self.button(bottom, 'Önceki sonucu aç…', self.choose_run).pack(side='left')
        self.button(bottom, 'Kullanım / çekim rehberi', lambda: os.startfile(ROOT / 'docs/karsilastirma.html')).pack(side='right')
        ttk.Label(setup, text='Süreler bu bilgisayara aittir. Model güven puanı ve tespit sayısı, doğruluk oranı değildir. Görüntüler bilgisayarda işlenir.', wraplength=1300).grid(row=2, column=0, columnspan=2, sticky='w', pady=(12, 0))
        review.columnconfigure(1, weight=1)
        review.rowconfigure(1, weight=1)
        toolbar = ttk.Frame(review)
        toolbar.grid(row=0, column=0, columnspan=2, sticky='ew', pady=(0, 10))
        ttk.Label(toolbar, text='Sonuç A:').pack(side='left')
        self.combo_a = ttk.Combobox(toolbar, textvariable=self.a, state='readonly', width=29)
        self.combo_a.pack(side='left', padx=(6, 16))
        ttk.Label(toolbar, text='Sonuç B:').pack(side='left')
        self.combo_b = ttk.Combobox(toolbar, textvariable=self.b, state='readonly', width=29)
        self.combo_b.pack(side='left', padx=6)
        self.combo_a.bind('<<ComboboxSelected>>', self.show_frame)
        self.combo_b.bind('<<ComboboxSelected>>', self.show_frame)
        ttk.Button(toolbar, text='Raporu aç', command=self.open_report).pack(side='right', padx=4)
        ttk.Button(toolbar, text='A için not ekle', command=self.notes).pack(side='right', padx=4)
        sidebar = ttk.Frame(review)
        sidebar.grid(row=1, column=0, sticky='nsew', padx=(0, 10))
        ttk.Label(sidebar, text='Görüntüler / video kareleri').pack(anchor='w', pady=(0, 6))
        self.frame_list = tk.Listbox(sidebar, width=24, exportselection=False, font=('Segoe UI', 9), relief='flat')
        scroll = ttk.Scrollbar(sidebar, orient='vertical', command=self.frame_list.yview)
        self.frame_list.configure(yscrollcommand=scroll.set)
        scroll.pack(side='right', fill='y')
        self.frame_list.pack(fill='both', expand=True)
        self.frame_list.bind('<<ListboxSelect>>', self.show_frame)
        panels = ttk.Frame(review)
        panels.grid(row=1, column=1, sticky='nsew')
        panels.rowconfigure(0, weight=1)
        self.previews = []
        for i, title in enumerate(['Orijinal görüntü', 'Sonuç A', 'Sonuç B']):
            panels.columnconfigure(i, weight=1, uniform='preview')
            p = Preview(panels, title, 'Aynı kare, aynı kaynak görüntü')
            p.grid(row=0, column=i, sticky='nsew', padx=3)
            self.previews.append(p)
            p.canvas.bind('<Button-1>', lambda e, slot=i: self.point(e, slot))
            label = ttk.Label(panels, textvariable=self.info[i], wraplength=340, font=('Segoe UI', 9))
            label.grid(row=1, column=i, sticky='new', padx=6, pady=(6, 2))
            label.bind('<Configure>', lambda e, widget=label: widget.configure(wraplength=max(120, e.width)))
        self.table = ttk.Treeview(review, columns=('task', 'state', 'mean', 'p95', 'calls'), show='tree headings', height=7)
        for key, name, width in [('#0', 'Model · bu deneyin toplamı', 330), ('task', 'Görev', 80), ('state', 'Durum', 130), ('mean', 'Ort. ms', 100), ('p95', 'p95 ms', 100), ('calls', 'Ölçüm', 80)]:
            self.table.heading(key, text=name)
            self.table.column(key, width=width, minwidth=55)
        self.table.grid(row=2, column=0, columnspan=2, sticky='ew', pady=(12, 0))
        self.table.bind('<Double-1>', self.model_details)
        ttk.Label(review, text='ms = milisaniye, düşük olması daha hızlıdır. p95 = ölçümlerin %95’inin altında kaldığı süre. Satıra çift tıkla: ayrıntı / hata.').grid(row=3, column=0, columnspan=2, sticky='w', pady=(6, 0))

    def add_files(self, paths):
        if self.busy:
            return
        from media_runner import IMAGE_TYPES, VIDEO_TYPES
        supported = IMAGE_TYPES | VIDEO_TYPES
        for path in paths:
            p = Path(path).resolve()
            if p.is_file() and p.suffix.lower() in supported and p not in self.files:
                self.files.append(p)
                self.filelist.insert('end', p.name)
        self.selection_text.set(f'{len(self.files)} dosya seçildi.')

    def pick_files(self):
        files = filedialog.askopenfilenames(title='Karşılaştırılacak fotoğraf / videolar', filetypes=[('Fotoğraf ve video', '*.jpg *.jpeg *.png *.webp *.bmp *.tif *.tiff *.mp4 *.avi *.mov *.mkv *.m4v *.webm')])
        self.add_files(files)

    def pick_folder(self):
        folder = filedialog.askdirectory(title='Görüntü klasörü (alt klasörler de eklenir)')
        if folder:
            self.add_files(sorted(Path(folder).rglob('*')))

    def remove_files(self):
        for i in reversed(self.filelist.curselection()):
            self.files.pop(i)
            self.filelist.delete(i)
        self.selection_text.set(f'{len(self.files)} dosya seçildi.')

    def options(self):
        window = tk.Toplevel(self.root)
        window.title('Karşılaştırma ayarları')
        window.transient(self.root)
        window.grab_set()
        frame = ttk.Frame(window, padding=22)
        frame.pack(fill='both', expand=True)
        for i, (label, variable, values) in enumerate([
            ('Nesne güven eşiği', self.threshold, ['0.15', '0.25', '0.40', '0.50']),
            ('Her kare için süre ölçümü tekrarı', self.repeats, ['1', '3', '5']),
            ('Videoda örnekleme aralığı (saniye)', self.interval, ['0.5', '1', '2', '5']),
            ('Video başına en fazla kare', self.max_frames, ['10', '30', '60', '120'])]):
            ttk.Label(frame, text=label).grid(row=i, column=0, sticky='w', pady=8, padx=(0, 14))
            ttk.Combobox(frame, textvariable=variable, values=values, state='readonly', width=12).grid(row=i, column=1)
        ttk.Label(frame, text='Kare sınırı aşılırsa video boyunca eşit aralıklarla örneklenir.\nHer model önce 3 kez ısınır. Açılış/ısınma süre ortalamasına girmez.\nModeller kendi giriş boyutlarıyla çalışır; bu bir telefon hız testi değildir.', wraplength=510).grid(row=4, column=0, columnspan=2, pady=15)
        ttk.Button(frame, text='Tamam', command=window.destroy).grid(row=5, column=1)

    def set_busy(self, value):
        self.busy = value
        for widget in self.controls:
            widget.configure(state='disabled' if value else 'normal')
        self.stop_button.configure(state='normal' if value else 'disabled')
        if value:
            self.progress.start(12)
        else:
            self.progress.stop()

    def start(self):
        if self.busy:
            return
        models = [k for k, v in self.selected.items() if v.get()]
        if not self.files or not models:
            messagebox.showinfo('Dosya ve model seç', 'Önce en az bir fotoğraf/video ekle ve bir model seç.', parent=self.root)
            return
        settings = {'threshold': float(self.threshold.get()), 'repeats': int(self.repeats.get()),
                    'video_interval_s': float(self.interval.get()), 'max_video_frames': int(self.max_frames.get())}
        self.cancel.clear()
        self.set_busy(True)
        self.status.set('Karşılaştırma hazırlanıyor. İlk modelin açılması biraz sürebilir…')
        paths = list(self.files)
        def work():
            try:
                run = run_comparison(paths, models, settings, self.cancel, lambda e: self.events.put(('progress', e)))
                self.events.put(('done', run))
            except Exception as exc:
                logging.exception('Comparison failed')
                self.events.put(('error', str(exc)))
        threading.Thread(target=work, daemon=True).start()

    def stop(self):
        self.cancel.set()
        self.status.set('Durduruluyor; tamamlanan sonuçlar korunuyor…')
        self.stop_button.configure(state='disabled')

    def poll(self):
        while True:
            try:
                kind, value = self.events.get_nowait()
            except queue.Empty:
                break
            if kind == 'progress':
                name = CATALOG.get(value.get('model'), {}).get('name', '')
                counts = f" · {value['done']}/{value['total']} kare" if 'total' in value else ''
                self.status.set((name + ' · ' if name else '') + value.get('stage', '') + counts)
            else:
                self.set_busy(False)
                if kind == 'done':
                    self.load_run(value)
                else:
                    self.status.set('İşlem tamamlanamadı: ' + value)
                    if not self.closing:
                        messagebox.showerror('Karşılaştırma hatası', value, parent=self.root)
                if self.closing:
                    self.root.destroy()
                    return
        self.root.after(100, self.poll)

    def choose_run(self):
        folder = filedialog.askdirectory(title='manifest.json içeren sonuç klasörünü seç', initialdir=ROOT / 'outputs/karsilastirma')
        if folder:
            self.load_run(Path(folder))

    def load_run(self, path):
        manifest = read_json(path / 'manifest.json')
        if not manifest or manifest.get('schema') != 1:
            messagebox.showerror('Sonuç açılamadı', 'Bu klasörde geçerli bir karşılaştırma sonucu yok.', parent=self.root)
            return
        self.run, self.manifest = path.resolve(), manifest
        self.frames = manifest['frames']
        names = [CATALOG[k]['name'] for k in manifest['models']]
        for combo in [self.combo_a, self.combo_b]:
            combo.configure(values=names)
        self.a.set(names[0])
        self.b.set(names[min(1, len(names) - 1)])
        self.frame_list.delete(0, 'end')
        for frame in self.frames:
            source = manifest['sources'][frame['source_id']]['name']
            suffix = '' if frame['time_s'] is None else f" · {frame['time_s']:.1f}s"
            self.frame_list.insert('end', source + suffix)
        self.table.delete(*self.table.get_children())
        for key in manifest['models']:
            s = manifest['results'].get(key, {})
            fmt = lambda field: f'{s[field]:.1f}' if field in s else '—'
            self.table.insert('', 'end', iid=key, text=CATALOG[key]['name'], values=(TASKS[CATALOG[key]['task']], STATES.get(s.get('status'), 'Çalıştırılmadı'), fmt('mean_ms'), fmt('p95_ms'), s.get('measured_calls', '—')))
        if self.frames:
            self.frame_list.selection_set(0)
        self.show_frame()
        self.tabs.select(1)
        self.status.set(f"{STATES.get(manifest['status'],manifest['status'])} · {len(self.frames)} kare · Sonuçlar: {self.run.name}")

    def current_frame(self):
        selection = self.frame_list.curselection()
        return self.frames[selection[0]] if selection else None

    def model_key(self, variable):
        return next((k for k, v in CATALOG.items() if v['name'] == variable.get()), None)

    def show_frame(self, event=None):
        frame = self.current_frame()
        for i, preview in enumerate(self.previews):
            self.results[i] = None
            self.info[i].set('')
            preview.show(None, 'Henüz sonuç yok.')
        if not frame:
            return
        with Image.open(self.run / frame['file']) as image:
            self.previews[0].show(image.convert('RGB'))
        self.info[0].set(f"{frame['width']} × {frame['height']} · {frame['id']}\nA ve B listesinden modelleri değiştirebilirsin.")
        for i, variable in [(1, self.a), (2, self.b)]:
            key = self.model_key(variable)
            directory = self.run / 'results' / key
            r = read_json(directory / (frame['id'] + '.json'))
            if not r:
                s = self.manifest['results'].get(key, {})
                self.info[i].set(s.get('error', 'Bu kare için tamamlanmış sonuç yok.'))
                continue
            with Image.open(directory / r['visual']) as image:
                self.previews[i].show(image.convert('RGB'))
            self.results[i] = (directory, r)
            if 'detections' in r:
                from collections import Counter
                counts = Counter(d['label'] for d in r['detections'])
                detail = ', '.join(f'{label}: {n}' for label, n in counts.items()) or 'Eşiği geçen tespit yok.'
                detail = f"{len(r['detections'])} tespit · " + detail
            elif 'regions' in r:
                detail = ' · '.join(f"{d['label']} %{d['percent']:.1f}" for d in sorted(r['regions'], key=lambda d: -d['percent'])[:5])
                detail += '\nRenkli alana tıkla: sınıfını oku.'
            else:
                detail = 'Tahmini mesafe: noktaya tıkla.\nRenk ölçeği 0–20 m; üstü aynı renkte.'
            self.info[i].set(f"{r['mean_ms']:.1f} ms / kare\n{detail}")

    def point(self, event, slot):
        if slot == 0 or not self.results[slot]:
            return
        preview = self.previews[slot]
        if not preview.bounds:
            return
        bx, by, bw, bh = preview.bounds
        if not bx <= event.x < bx + bw or not by <= event.y < by + bh:
            return
        x = min(preview.image.width - 1, int((event.x - bx) / bw * preview.image.width))
        y = min(preview.image.height - 1, int((event.y - by) / bh * preview.image.height))
        directory, r = self.results[slot]
        if 'depth_file' in r:
            import numpy as np
            depth = np.load(directory / r['depth_file'], allow_pickle=False, mmap_mode='r')
            self.info[slot].set(f"{r['mean_ms']:.1f} ms / kare\nSeçtiğin nokta ({x}, {y}): yaklaşık {float(depth[y,x]):.2f} m\nGerçek ölçümle karşılaştır; kesin mesafe değil.")
        elif 'mask_file' in r:
            from comparison_catalog import CITY_TR
            with Image.open(directory / r['mask_file']) as mask:
                label = CITY_TR[mask.getpixel((x, y))]
            self.info[slot].set(f"{r['mean_ms']:.1f} ms / kare\nSeçtiğin alan: {label}\n({x}, {y})")

    def notes(self):
        frame, key = self.current_frame(), self.model_key(self.a)
        if not frame or not key:
            return
        run = self.run
        notes_path = run / 'reviews.json'
        records = read_json(notes_path, {})
        note_id = frame['id'] + '/' + key
        saved = records.get(note_id, {})
        window = tk.Toplevel(self.root)
        window.title('Gözlem notu · ' + CATALOG[key]['name'])
        window.transient(self.root)
        window.grab_set()
        panel = ttk.Frame(window, padding=22)
        panel.pack(fill='both', expand=True)
        ttk.Label(panel, text=f"{frame['id']} · {CATALOG[key]['name']}", font=('Segoe UI', 12, 'bold')).pack(anchor='w', pady=(0, 10))
        variables = {}
        for field, label in [('missed', 'Kaçırdığı nesne / alan'), ('false_positive', 'Yanlış tespit / yanlış boyadığı alan'), ('distance', 'Nesne + gerçek mesafe + model tahmini (varsa)'), ('other', 'Diğer gözlemler')]:
            ttk.Label(panel, text=label).pack(anchor='w', pady=(8, 3))
            variable = tk.StringVar(value=saved.get(field, ''))
            ttk.Entry(panel, textvariable=variable, width=72).pack(fill='x')
            variables[field] = variable
        def save():
            from datetime import datetime, timezone
            records[note_id] = dict(frame_id=frame['id'], model=key, reviewed=True, updated_utc=datetime.now(timezone.utc).isoformat(), **{k: v.get() for k, v in variables.items()})
            atomic_json(notes_path, records)
            window.destroy()
            self.status.set('Gözlem notu kaydedildi. Bu notlar henüz otomatik doğruluk puanı üretmez.')
        ttk.Button(panel, text='Notu kaydet', command=save, style='Primary.TButton').pack(anchor='e', pady=(18, 0))

    def model_details(self, event=None):
        selected = self.table.selection()
        if not selected:
            return
        key = selected[0]
        s = self.manifest['results'].get(key, {})
        text = f"{CATALOG[key]['name']}\nGirdi: {CATALOG[key]['input']}\nKapsam: {CATALOG[key]['scope']}\n"
        text += f"Açılış: {s.get('load_ms',0)/1000:.1f} s · Isınma: {s.get('warmup_ms',0)/1000:.1f} s\nDonanım: {s.get('hardware',{}).get('name','—')}\n"
        if s.get('error'):
            text += '\nHata: ' + s['error'] + '\n\nKayıt: ' + str(self.run / 'results' / key / 'worker.log')
        messagebox.showinfo('Model ayrıntıları', text, parent=self.root)

    def open_report(self):
        if self.run:
            os.startfile(self.run / 'rapor.html')

    def close(self):
        if self.busy:
            self.closing = True
            self.stop()
        else:
            self.root.destroy()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    (ROOT / 'reports').mkdir(exist_ok=True)
    logging.basicConfig(filename=ROOT / 'reports/comparison-ui.log', encoding='utf-8', level=logging.INFO)
    if os.name == 'nt':
        try:
            import ctypes
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except (AttributeError, OSError):
            pass
    root = tk.Tk()
    def callback_error(kind, value, tb):
        logging.error('UI callback', exc_info=(kind, value, tb))
        messagebox.showerror('Arayüz hatası', str(value), parent=root)
    root.report_callback_exception = callback_error
    ComparisonApp(root, args.report)
    root.mainloop()


if __name__ == '__main__':
    main()
