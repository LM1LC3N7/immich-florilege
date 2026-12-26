"""Writes the weights of an ONNX model on 16 bits, as in Google's own files: tf2onnx had widened them.

Nothing is lost, else it fails. A Cast after each weight keeps the file readable by any ONNX tool.
"""

import sys

import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

for path in sys.argv[1:]:
    model = onnx.load(path)
    casts = []
    for weight in model.graph.initializer:
        if weight.data_type != TensorProto.FLOAT:
            continue
        wide = numpy_helper.to_array(weight)
        half = wide.astype(np.float16)
        if not np.array_equal(half.astype(np.float32), wide):
            sys.exit(f"{path}: {weight.name} does not fit on 16 bits")
        name = weight.name
        weight.CopyFrom(numpy_helper.from_array(half, name + "/half"))
        casts.append(helper.make_node("Cast", [name + "/half"], [name], to=TensorProto.FLOAT))
    nodes = casts + list(model.graph.node)
    del model.graph.node[:]
    model.graph.node.extend(nodes)
    onnx.checker.check_model(model)
    onnx.save(model, path)
