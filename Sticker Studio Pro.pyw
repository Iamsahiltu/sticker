"""
Sticker Studio Pro — Direct Launcher (no console window)
Double-click this file to open the desktop app silently.
"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

try:
    from studio_app import StickerStudioApp
    app = StickerStudioApp()
    app.mainloop()
except Exception as e:
    import traceback
    err_msg = traceback.format_exc()
    try:
        import tkinter as tk
        from tkinter import messagebox
        root = tk.Tk()
        root.withdraw()
        messagebox.showerror("Sticker Studio Pro — Launch Error", f"Failed to start Sticker Studio Pro:\n\n{e}\n\nTraceback:\n{err_msg}")
    except Exception:
        print(f"Error launching Sticker Studio Pro: {err_msg}", file=sys.stderr)
