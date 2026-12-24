"""Extract YOLO at the last shared feature before its branches. export_sanpo checks both paths."""
import onnx
import onnxruntime as ort


def split_yolo(source):
    model=onnx.load(source)
    inputs=[v.name for v in model.graph.input]
    outputs=[v.name for v in model.graph.output]
    cut=[v for n in model.graph.node for v in n.output if v.endswith('/model.4/cv2/act/Mul_output_0')]
    if inputs!=['rgb'] or outputs!=['labels'] or len(cut)!=1:
        raise ValueError("YOLO graph or split boundary changed")
    a,b=[source.parent/f'YOLO-{i}.onnx' for i in (1,2)]
    onnx.utils.extract_model(str(source),str(a),inputs,cut)
    onnx.utils.extract_model(str(source),str(b),cut,outputs)
    options=ort.SessionOptions()
    options.intra_op_num_threads=4
    return [ort.InferenceSession(str(f),options,providers=['CPUExecutionProvider']) for f in (a,b)]
