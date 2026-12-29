"""Retry difficult forward-fold transitions without a previous frame's tracking state."""
import numpy as np


def repair(source, model, path):
    import cv2
    import mediapipe as mp
    vision = mp.tasks.vision
    opts = vision.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=str(model),delegate=mp.tasks.BaseOptions.Delegate.CPU),
        running_mode=vision.RunningMode.IMAGE,num_poses=1,min_pose_detection_confidence=.35)
    cap = cv2.VideoCapture(str(source))
    frames=np.memmap(path,mode='r+',dtype='<f4',offset=20).reshape(-1,33,4)
    # The camera and performer footprint are fixed in this master. A tracking flip
    # can put the inferred ankle near the head with high visibility.
    def wrong(arr):
        return ((arr[:,[27,28],1].min(axis=1)<.755) |
                (arr[:,[23,24],1].mean(axis=1)<.47) |
                (arr[:,[23,24],1].mean(axis=1)>.84))
    mask=wrong(frames)
    windows=np.zeros_like(mask)
    for start,end in [(494.8,499.8),(513,515.6),(532.8,533.6),(551.8,553.1),(569.6,570.4),(590,590.95)]:
        windows[int(start*25):int(end*25)]=True
    indices=np.where(mask | windows)[0]
    last=-2
    replaced=0
    with vision.PoseLandmarker.create_from_options(opts) as landmarker:
        for idx in indices:
            if last+1!=idx:
                cap.set(cv2.CAP_PROP_POS_FRAMES,int(idx))
            ok,image=cap.read()
            last=idx
            if not ok:
                continue
            rgb=cv2.cvtColor(cv2.resize(image,(1280,720)),cv2.COLOR_BGR2RGB)
            result=landmarker.detect(mp.Image(image_format=mp.ImageFormat.SRGB,data=rgb))
            if not result.pose_landmarks:
                continue
            new=np.asarray([(p.x,p.y,p.visibility,p.presence) for p in result.pose_landmarks[0]])
            if not wrong(new[None])[0]:
                frames[idx]=new
                replaced+=1
    cap.release()
    invalid=wrong(frames)
    frames[invalid]=0
    frames.flush()
    print("Rechecked",len(indices),"replaced",replaced,"unusable",invalid.sum())
