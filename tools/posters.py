"""Local-only stills for the eight course choices."""
import cv2
from pathlib import Path

def posters(folder, source=Path("app/src/main/res/raw/master.mp4")):
    cap=cv2.VideoCapture(str(source))
    left_edges=[310,235,500,482,320,460,315,555]
    for number,t in enumerate([53,147.8,233,318,384.6,490,605.4,658.8],start=1):
        cap.set(cv2.CAP_PROP_POS_FRAMES,round(t*25))
        ok,frame=cap.read()
        if not ok: raise RuntimeError("Missing preview frame")
        # Use a square viewport with shot-specific centering to avoid edge labels.
        height=frame.shape[0]
        x=round(left_edges[number-1] * height/1080)
        crop=frame[:,x:x+height]
        thumb=cv2.resize(crop,(480,480),interpolation=cv2.INTER_AREA)
        if not cv2.imwrite(str(folder/f"form{number}.jpg"),thumb,[cv2.IMWRITE_JPEG_QUALITY,92]):
            raise RuntimeError("Could not save preview")
    cap.release()

if __name__=="__main__":
    posters(Path("app/src/main/assets/generated"))
