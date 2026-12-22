"""Independent host integration test using generated UnityFS files and the app's real repacker.
Run separately from the resolver suite with Pillow, lz4, Brotli, attrs and fsspec.
No game resources, network, device or PC executable required.
"""
import sys,types
from pathlib import Path
app=Path(__file__).resolve().parents[2]
sys.path[:0]=[str(app/'main/python'),str(app/'main/python/vendor')]
sys.path.append(str(app.parent/'build/python/pip/release/common'))
# Native Android texture decoders aren't available on the host, these test textures are raw RGBA.
sys.modules.setdefault("texture2ddecoder",types.ModuleType("texture2ddecoder"))
from repacker import repacker
from UnityPy.helpers.Tpk import get_typetree_node
from UnityPy.helpers.UnityVersion import UnityVersion
from UnityPy.helpers.TypeTreeHelper import write_typetree
from UnityPy.streams import EndianBinaryWriter
ver=UnityVersion.from_str('2022.3.22f1')

import json
import tempfile
import struct
from PIL import Image
from repacker.spine_skeleton import read_skel_42, write_skel_42
from resolver import resolve_mod_folder

def empty(n):
    if n.m_Type == 'string':
        return ''
    if n.m_Type == 'TypelessData':
        return b''
    if not n.m_Children:
        return 0
    if n.m_Children[0].m_Type == 'Array':
        return []
    return {c.m_Name:empty(c) for c in n.m_Children}


def fixture(pages, stem='char001206', suffix=''):
    """Build a test Android SerializedFile v17 in a UnityFS v7 container."""
    types=[49,28]
    objects=[(49,dict(m_Name=stem+'.atlas'+('.txt' if suffix else ''),m_Script='before')),
             (49,dict(m_Name=stem+'.skel'+suffix,m_Script='before')),
             (49,dict(m_Name='unrelated',m_Script='untouched'))]
    for name in pages:
        objects.append((28,dict(m_Name=name,m_Width=2,m_Height=2,m_TextureFormat=4,
                                m_CompleteImageSize=16, m_MipCount=1,m_ImageCount=1,m_TextureDimension=2,
                                **{'image data':bytes(16)})))
    m=b'2022.3.22f1\0'+struct.pack('<iBi',13,0,len(types))
    for typ in types:
        m+=struct.pack('<iBh',typ,0,-1)+bytes(16)
    m+=struct.pack('<i',len(objects))
    body=b''
    for i,(typ,values) in enumerate(objects):
        node=get_typetree_node(typ,ver)
        obj=empty(node)
        obj.update(values)
        writer=EndianBinaryWriter(endian='<')
        write_typetree(obj,node,writer)
        data=writer.bytes
        m+=bytes(-len(m)%4)+struct.pack('<qIIi',i+1,len(body),len(data),types.index(typ))
        body+=data+bytes(-len(data)%8)
    m+=bytes(9)
    start=((20+len(m)+15)//16)*16
    serialized=struct.pack('>IIII',len(m),start+len(body),17,start)+bytes(4)+m+bytes(start-20-len(m))+body
    length=len(serialized)
    index=bytes(16)+struct.pack('>IIIHIQQI',1,length,length,0,1,0,length,4)+b'CAB-fixture\0'
    def header(size):
        head=b'UnityFS\0'+struct.pack('>I',7)+b'5.x.x\0'+b'2022.3.22f1\0'+struct.pack('>QIII',size,len(index),len(index),64)
        return head+bytes(-len(head)%16)
    return header(len(header(0))+len(index)+length)+index+serialized


def exercise(root, pages, source_format='skel', count=1, success=True):
    root.mkdir()
    src=root/'__data'
    before=fixture(pages)
    src.write_bytes(before)
    mod=root/'stage'
    mod.mkdir()
    dst=root/'output/__data'
    skeleton={'skeleton':{'spine':'4.2.43'},'bones':[{'name':'root'}],'slots':[],'skins':[],'animations':{}}
    if source_format == 'skel':
        (mod/'char001206.skel').write_bytes(write_skel_42(skeleton))
    else:
        skeleton['skeleton']['spine']='4.1.24'
        (mod/'char001206.json').write_text(json.dumps(skeleton))
    atlas=[]
    for i in range(count):
        name='char001206'+('_'+str(i) if i else '')+'.png'
        Image.new('RGBA',(8,8),(12,100,212+i,255)).save(mod/name)
        atlas.append(name+'\nsize: 8,8\nfilter: Linear,Linear\nregion'+str(i)+'\nbounds: 0,0,8,8')
    (mod/'char001206.atlas').write_text('\n\n'.join(atlas)+'\n')
    ok,msg,unmatched=repacker.repack_bundle(str(src),str(mod),str(dst),False,pc_skin=True)
    assert src.read_bytes()==before
    if not success:
        assert not ok and not dst.exists(),msg
        return
    assert ok and not unmatched, (msg,unmatched)
    assert dst.read_bytes()!=before
    env=repacker.UnityPy.load(str(dst))
    assets={o.peek_name():o.read() for o in env.objects}
    assert assets['unrelated'].m_Script=='untouched'
    raw=assets['char001206.skel'].m_Script.encode('utf-8','surrogateescape')
    assert read_skel_42(raw)['bones'][0]['name']=='root'
    for page in pages:
        assert page+'.png' in assets['char001206.atlas'].m_Script
        texture=assets[page]
        assert texture.m_Width>=8 and texture.m_Height>=8
        assert b'\x0c\x64\xd4\xff' in bytes(texture.image_data)
    print('Verified by reopening',root.name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as td:
        folder=Path(td)
        exercise(folder/'standing',['char001206'])
        exercise(folder/'pc-json',['char001206_1'],source_format='json')
        exercise(folder/'pc-multipage',['char001206'],count=2)
        exercise(folder/'incompatible',['other'],success=False)
        print('4 UnityFS fixture checks passed')

