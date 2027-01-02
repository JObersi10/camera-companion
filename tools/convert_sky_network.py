"""Turns the sky network "skysegsmall" into the file tracking/src/main/assets/skyseg.onnx.

The network was trained by xiongzhu666 (MIT licence) and is published for the ncnn runtime:
https://github.com/xiongzhu666/Sky-Segmentation-and-Post-processing
Usage: put skysegsmall_sim-opt-fp16.bin and .param here as sky.bin and sky.param, then run this with
numpy and onnx installed. The weights stay the same, only the container changes.
"""
import numpy as np, onnx, struct
from onnx import helper as h, TensorProto as T, numpy_helper as nh
b=open('sky.bin','rb').read(); p=0; nodes=[]; init=[]; alias={}
def const(n,a): init.append(nh.from_array(a,n)); return n
ln=[l.split() for l in open('sky.param')][2:]
for w in ln:
    t,name,ni,no=w[0],w[1],int(w[2]),int(w[3]); i=[alias.get(x,x) for x in w[4:4+ni]]; o=w[4+ni:4+ni+no]; k={int(a.split('=')[0]):a.split('=')[1] for a in w[4+ni+no:]}
    if t=='Input': continue
    if t=='Split':
        for x in o: alias[x]=i[0]
    elif t=='Convolution':
        out,ks,dil,st,pad,bias,n=int(k[0]),int(k[1]),int(k.get(2,1)),int(k.get(3,1)),int(k.get(4,0)),int(k.get(5,0)),int(k[6]); act=int(k.get(9,0)); assert act in(0,1,4),(act,k)
        tag=struct.unpack('<I',b[p:p+4])[0]; p+=4
        if tag==0x01306B47: W=np.frombuffer(b,'<f2',n,p); p+=(n*2+3)//4*4
        else: assert tag==0,hex(tag); W=np.frombuffer(b,'<f4',n,p); p+=n*4
        W=W.astype('f4').reshape(out,-1,ks,ks); inp=[i[0],const(name+'.w',W.astype('f2'))]
        # stored with half precision, as in the source, and widened when the network is loaded
        nodes.append(h.make_node('Cast',[inp[1]],[name+'.wf'],to=T.FLOAT)); inp[1]=name+'.wf'
        if bias: inp.append(const(name+'.b',np.frombuffer(b,'<f4',out,p).copy())); p+=out*4
        r=o[0]+('_c' if act else '')
        nodes.append(h.make_node('Conv',inp,[r],kernel_shape=[ks,ks],dilations=[dil]*2,strides=[st]*2,pads=[pad]*4))
        if act: nodes.append(h.make_node('Relu' if act==1 else 'Sigmoid',[r],[o[0]]))
    elif t=='Interp':
        s=const(name+'.s',np.array([int(k[3]),int(k[4])],'i8')); a=name
        nodes+= [h.make_node('Shape',[i[0]],[a+'.sh'],end=2),h.make_node('Concat',[a+'.sh',s],[a+'.sz'],axis=0),h.make_node('Resize',[i[0],'','',a+'.sz'],[o[0]],mode='linear',coordinate_transformation_mode='half_pixel')]
    elif t=='Pooling': nodes.append(h.make_node('MaxPool',i,o,kernel_shape=[int(k[1])]*2,strides=[int(k[2])]*2,ceil_mode=1))
    elif t=='BinaryOp': assert k.get(0,'0')=='0'; nodes.append(h.make_node('Add',i,o))
    elif t=='Concat': nodes.append(h.make_node('Concat',i,o,axis=1))
    elif t=='Sigmoid': nodes.append(h.make_node('Sigmoid',i,o))
assert p==len(b),(p,len(b))
sig=[x for n in nodes if n.op_type=='Sigmoid' for x in n.output]; print(sig)
out='1959'
# only what leads to the finished answer
need={out}; keep=[]
for n in reversed(nodes):
    if set(n.output)&need: keep.append(n); need|=set(n.input)
keep.reverse(); init=[x for x in init if x.name in need]
g=h.make_graph(keep,'sky',[h.make_tensor_value_info('input.1',T.FLOAT,[1,3,384,384])],[h.make_tensor_value_info(out,T.FLOAT,[1,1,384,384])],init)
m=h.make_model(g,opset_imports=[h.make_opsetid('',17)],ir_version=8,producer_name='converted from skysegsmall (MIT, xiongzhu666)'); onnx.checker.check_model(m); onnx.save(m,'skyseg.onnx')
