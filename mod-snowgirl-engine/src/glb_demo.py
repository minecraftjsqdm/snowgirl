import json, struct, sys, zlib, math
from pathlib import Path

out = Path(sys.argv[1]) / 'assets/snowgirl_engine'
(out/'cine').mkdir(parents=True, exist_ok=True)
(out/'models').mkdir(exist_ok=True)
blob = bytearray(4)
views, acc = [], []
def view(data, **opts):
    views.append(dict(buffer=0, byteOffset=len(blob), byteLength=len(data), **opts))
    blob.extend(data)
    blob.extend(bytes(-len(blob)%4))
    return len(views)-1

def accessor(v, count, typ, component=5126, offset=0, **opts):
    acc.append(dict(bufferView=v, byteOffset=offset, count=count, type=typ, componentType=component, **opts))
    return len(acc)-1

def floats(data, width, **opts):
    return accessor(view(struct.pack('<%df'%len(data), *data)), len(data)//width,
                    {1:'SCALAR',3:'VEC3',4:'VEC4',16:'MAT4'}[width], **opts)

def png_chunk(tag, data):
    return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))

# 冰蓝、金色相间的折纸风标，腰部在两根骨骼间过渡。
vertices = [(-.16,0,0),(.16,0,0),(-.2,1,85),(.2,1,85),(-.55,1.5,170),(.55,1.5,170),(0,2,255)]
v = view(b''.join(struct.pack('<6f2H8B',x,y,0,0,0,-1,round((x+.55)/1.1*65535),round(y*32767),0,1,0,0,255-w,w,0,0) for x,y,w in vertices), byteStride=36)
attrs = dict(POSITION=accessor(v,7,'VEC3',min=[-.55,0,0],max=[.55,2,0]), NORMAL=accessor(v,7,'VEC3',offset=12),
             TEXCOORD_0=accessor(v,7,'VEC2',5123,24,normalized=True), JOINTS_0=accessor(v,7,'VEC4',5121,28), WEIGHTS_0=accessor(v,7,'VEC4',5121,32,normalized=True))
indices=accessor(view(bytes([0,2,1,1,2,3,2,4,3,3,4,5,4,6,5])),15,'SCALAR',5121)
identity=[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
inv=floats(identity+identity[:13]+[-1,0,1],16)
times=floats([0,1,2],1,min=[0],max=[2])
r=math.sqrt(.5)
rot=floats([0,0,0,1,0,0,r,r,0,0,0,1],4)
move=floats([0,0,0,.2,0,0,0,0,0],3)
png=b'\x89PNG\r\n\x1a\n'+png_chunk(b'IHDR',struct.pack('>2I5B',8,8,8,2,0,0,0))+png_chunk(b'IDAT',zlib.compress(b''.join(b'\0'+bytes.fromhex('ffcb52' if y in (3,6) else '35dbff' if y>3 else '4369df')*8 for y in range(8))))+png_chunk(b'IEND',b'')
image=view(png)
model=dict(asset={'version':'2.0'},scene=0,scenes=[dict(nodes=[0,2])],nodes=[dict(name='base',children=[1]),dict(name='tip',translation=[0,1,0]),dict(mesh=0,skin=0)],
           skins=[dict(joints=[0,1],inverseBindMatrices=inv)],meshes=[dict(primitives=[dict(attributes=attrs,indices=indices,material=0)])],
           images=[dict(bufferView=image,mimeType='image/png')],textures=[dict(source=0)],materials=[dict(doubleSided=True,pbrMetallicRoughness=dict(baseColorTexture=dict(index=0)))],
           animations=[dict(name='wave',samplers=[dict(input=times,output=rot,interpolation='LINEAR'),dict(input=times,output=move,interpolation='STEP')],
                            channels=[dict(sampler=0,target=dict(node=1,path='rotation')),dict(sampler=1,target=dict(node=0,path='translation'))])],
           buffers=[dict(byteLength=len(blob))],bufferViews=views,accessors=acc)
js=json.dumps(model,separators=(',',':')).encode()
js+=b' '*(-len(js)%4)
(out/'models/pennant.glb').write_bytes(struct.pack('<4s4I',b'glTF',2,28+len(js)+len(blob),len(js),0x4e4f534a)+js+struct.pack('<2I',len(blob),0x004e4942)+blob)
scene=dict(length=400,tracks=[dict(name='镜头',kind='camera',keys=[dict(t=0,y=2,z=.5)]),
    dict(name='风标',kind='glb',id='snowgirl_engine:models/pennant.glb',animation='wave',loop=True,keys=[dict(t=0,x=.3,y=1,z=4)]),
    dict(name='摆动',kind='bone',target='风标',id='base',channel='rotation',keys=[dict(t=0),dict(t=200,roll=-20),dict(t=400)])],
    cues=[dict(t=0,duration=400,type='text',value='冰晶风标   ·   空格暂停或继续，退格结束')])
(out/'cine/glb_demo.json').write_text(json.dumps(scene,ensure_ascii=False,indent=2),encoding='utf-8')
