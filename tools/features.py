"""Vectorized counterpart of Features.measure. All inputs are image-plane positions."""
from pathlib import Path
import struct
import numpy as np


def export(path: Path, destination: Path | None = None):
    with path.open("rb") as stream:
        magic,w,h,fps,count=struct.unpack("<4s4I", stream.read(20))
        assert magic==b"BDJ1"
        data=np.fromfile(stream,dtype="<f4").reshape(count,33,4)
    xy=data[:,:,:2]*np.array([w,h],dtype=np.float32)
    xy[(data[:,:,2:]<.32).any(axis=2) | (data[:,:,:2]<-.08).any(axis=2)
       | (data[:,:,:2]>1.08).any(axis=2)]=np.nan
    def length(v):
        return np.sqrt((v*v).sum(axis=1))
    def angle(i,j,k):
        a=xy[:,i]-xy[:,j]
        b=xy[:,k]-xy[:,j]
        denom=length(a)*length(b)
        denom[denom<1e-4]=np.nan
        return np.degrees(np.arccos(np.clip((a*b).sum(axis=1)/denom,-1,1)))
    shoulder=(xy[:,11]+xy[:,12])*.5
    hip=(xy[:,23]+xy[:,24])*.5
    trunk=shoulder-hip
    line=xy[:,11]-xy[:,12]
    center=(shoulder[:,1]+hip[:,1])*.5
    nose=xy[:,0,0]-shoulder[:,0]
    # Upright preparation and a separate neutral stance before the seven heel raises.
    idle=slice(1*fps,4*fps)
    foot=xy[:,[29,30,31,32],1].mean(axis=1)
    sw=np.nanmedian(length(line)[idle])
    torso=np.nanmedian(length(trunk)[idle])
    height=np.nanmedian((foot-xy[:,0,1])[idle])
    base=np.nanmedian(center[656*fps:658*fps])
    offset=np.nanmedian(nose[idle])
    features=np.stack([
        angle(11,13,15),angle(12,14,16),angle(13,11,23),angle(14,12,24),
        angle(11,23,25),angle(12,24,26),angle(23,25,27),angle(24,26,28),
        angle(25,27,31),angle(26,28,32),np.degrees(np.arctan2(trunk[:,0],-trunk[:,1])),
        np.degrees(np.arctan2(line[:,1],np.abs(line[:,0]))),(nose-offset)/sw,
        length(xy[:,15]-xy[:,27])/torso,length(xy[:,16]-xy[:,28])/torso,
        (base-center)/height],axis=1)
    with (destination or path.with_name('features.bin')).open('wb') as dest:
        dest.write(struct.pack('<4s3I5f',b'ANG1',count,fps,features.shape[1],sw,torso,height,base,offset))
        dest.write(features.astype('<f4').tobytes())
    print(f"Reference: {count} frames, {sw:.1f}px shoulders, {torso:.1f}px torso, {height:.1f}px stance")


if __name__=="__main__":
    export(Path('app/reference/pose.bin'),Path('app/src/main/assets/generated/features.bin'))
