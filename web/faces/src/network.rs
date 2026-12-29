//! Runs a small neural network: only the operations of the two models, like `Network.kt`, step by step and in the same
//! order, so that both give the same values.
//!
//! All is prepared once: shapes are fixed, and arrays are shared by the steps that do not need them at the same time.

use crate::model::{Mistake, Model, Node, size};
use std::collections::{HashMap, HashSet};

/// By pieces that stay in the fastest memory of the processor.
const PIECE: usize = 512;

#[derive(Clone)]
struct Tensor {
    shape: Vec<usize>,
    /// Which of the arrays.
    data: usize,
}

type Work = Box<dyn Fn(&[Vec<f32>], &mut [f32])>;

struct Step {
    out: usize,
    /// Reads any of the arrays but the one it writes.
    work: Work,
}

pub struct Network {
    arrays: Vec<Vec<f32>>,
    steps: Vec<Step>,
    input: usize,
    outputs: Vec<usize>,
}

impl Network {
    /// # Errors
    /// The model has an operation that the two of the application do not.
    pub fn new(model: Model, input_shape: &[usize]) -> Result<Self, Mistake> {
        Builder::default().build(model, input_shape)
    }

    pub fn input(&mut self) -> &mut [f32] {
        &mut self.arrays[self.input]
    }

    #[must_use]
    pub fn output(&self, index: usize) -> &[f32] {
        self.outputs.get(index).map_or(&[], |output| &self.arrays[*output])
    }

    /// From [`Self::input`] to [`Self::output`].
    pub fn run(&mut self) {
        for step in &self.steps {
            // Out of the list meanwhile: no step reads the array that it writes.
            let mut out = std::mem::take(&mut self.arrays[step.out]);
            (step.work)(&self.arrays, &mut out);
            self.arrays[step.out] = out;
        }
    }
}

#[derive(Default)]
struct Builder {
    arrays: Vec<Vec<f32>>,
    steps: Vec<Step>,
    tensors: HashMap<String, Tensor>,
    integers: HashMap<String, Vec<i64>>,
    /// Trained values: their arrays are never lent to a step.
    constants: HashSet<String>,
    /// Arrays that no later step reads, by size.
    free: HashMap<usize, Vec<usize>>,
}

impl Builder {
    fn build(mut self, model: Model, input_shape: &[usize]) -> Result<Network, Mistake> {
        for (name, weight) in model.weights {
            if weight.integers.is_empty() {
                let data = self.keep(weight.floats);
                self.tensors.insert(name.clone(), Tensor { shape: weight.shape, data });
            } else {
                self.integers.insert(name.clone(), weight.integers);
            }
            self.constants.insert(name);
        }
        let input = self.keep(vec![0.0; input_shape.iter().product()]);
        self.tensors.insert(model.input.clone(), Tensor { shape: input_shape.to_vec(), data: input });
        let mut last_use = HashMap::new();
        for (index, node) in model.nodes.iter().enumerate() {
            for name in &node.inputs {
                last_use.insert(name.as_str(), index);
            }
        }
        for (index, node) in model.nodes.iter().enumerate() {
            let made = self.prepare(node)?;
            self.tensors.insert(node.outputs[0].clone(), made);
            for name in node.inputs.iter().collect::<HashSet<_>>() {
                let is_free = last_use[name.as_str()] == index
                    && !self.constants.contains(name)
                    && *name != model.input
                    && !model.outputs.contains(name);
                if is_free {
                    let data = self.tensor(name)?.data;
                    self.release(data);
                }
            }
        }
        let outputs = model.outputs.iter().map(|name| Ok(self.tensor(name)?.data)).collect::<Result<_, Mistake>>()?;
        Ok(Network { arrays: self.arrays, steps: self.steps, input, outputs })
    }

    fn keep(&mut self, array: Vec<f32>) -> usize {
        self.arrays.push(array);
        self.arrays.len() - 1
    }

    fn release(&mut self, data: usize) {
        self.free.entry(self.arrays[data].len()).or_default().push(data);
    }

    fn tensor(&self, name: &str) -> Result<Tensor, Mistake> {
        self.tensors.get(name).cloned().ok_or_else(|| format!("No {name}"))
    }

    fn new_tensor(&mut self, shape: Vec<usize>) -> Tensor {
        let size = shape.iter().product();
        let data = self.free.get_mut(&size).and_then(Vec::pop).unwrap_or_else(|| self.keep(vec![0.0; size]));
        Tensor { shape, data }
    }

    fn step(&mut self, out: Tensor, work: impl Fn(&[Vec<f32>], &mut [f32]) + 'static) -> Tensor {
        self.steps.push(Step { out: out.data, work: Box::new(work) });
        out
    }

    fn prepare(&mut self, node: &Node) -> Result<Tensor, Mistake> {
        let x = self.tensor(&node.inputs[0])?;
        let ints = |name: &str| node.ints.get(name).cloned().ok_or_else(|| format!("No {name}"));
        let given = |builder: &Self, index: usize| {
            let name = node.inputs.get(index).ok_or("Too few inputs")?;
            builder.integers.get(name).cloned().ok_or_else(|| format!("No {name}"))
        };
        Ok(match node.kind.as_str() {
            // Only from 16 to 32 bits, done while reading the file.
            "Cast" if self.constants.contains(&node.inputs[0]) => {
                self.constants.extend(node.outputs.iter().cloned());
                x
            }
            "Conv" => self.conv(node, &x)?,
            "PRelu" => {
                let slope = self.tensor(&node.inputs[1])?;
                self.prelu(&x, &slope)?
            }
            "Add" => self.combine(node, &x, |a, b| a + b)?,
            "Sub" => self.combine(node, &x, |a, b| a - b)?,
            "Mul" => self.combine(node, &x, |a, b| a * b)?,
            "Div" => self.combine(node, &x, |a, b| a / b)?,
            "Neg" => self.each(&x, |v| -v),
            "Sqrt" => self.each(&x, f32::sqrt),
            "Reciprocal" => self.each(&x, |v| 1.0 / v),
            "Relu" => self.each(&x, |v| v.max(0.0)),
            "Sigmoid" => self.each(&x, |v| 1.0 / (1.0 + (-v).exp())),
            "ReduceMean" => self.reduce(&x, &ints("axes")?, true),
            "ReduceSum" => {
                let axes = given(self, 1)?;
                self.reduce(&x, &axes, false)
            }
            "Transpose" => {
                let order: Vec<_> = ints("perm")?.into_iter().map(size).collect();
                let strides = strides(&x.shape);
                let shape: Vec<_> = order.iter().map(|axis| x.shape[*axis]).collect();
                let jumps: Vec<_> = order.iter().map(|axis| strides[*axis]).collect();
                let from = positions(&shape, &jumps, 0);
                self.gather(&x, shape, from)
            }
            "Reshape" => {
                let wanted = given(self, 1)?;
                self.reshape(&x, &wanted)?
            }
            "Squeeze" => self.copy(&x, x.shape[1..].to_vec())?,
            "Slice" => {
                let (starts, ends, axes) = (given(self, 1)?, given(self, 2)?, given(self, 3)?);
                self.slice(&x, &starts, &ends, &axes)?
            }
            "Concat" => self.concat(node, size(ints("axis")?[0]))?,
            "Pad" => {
                let pads = given(self, 1)?;
                self.pad(&x, &pads)?
            }
            "MaxPool" => self.max_pool(node, &x)?,
            other => return Err(format!("Operation {other}")),
        })
    }

    fn each(&mut self, x: &Tensor, change: impl Fn(f32) -> f32 + 'static) -> Tensor {
        let out = self.new_tensor(x.shape.clone());
        let from = x.data;
        self.step(out, move |arrays, out| {
            for (out, value) in out.iter_mut().zip(&arrays[from]) {
                *out = change(*value);
            }
        })
    }

    fn combine(
        &mut self,
        node: &Node,
        a: &Tensor,
        operation: impl Fn(f32, f32) -> f32 + 'static,
    ) -> Result<Tensor, Mistake> {
        let b = self.tensor(&node.inputs[1])?;
        let (first, second) = (a.data, b.data);
        if a.shape == b.shape {
            let out = self.new_tensor(a.shape.clone());
            return Ok(self.step(out, move |arrays, out| {
                for ((out, a), b) in out.iter_mut().zip(&arrays[first]).zip(&arrays[second]) {
                    *out = operation(*a, *b);
                }
            }));
        }
        let shape = common(&a.shape, &b.shape)?;
        let (in_a, in_b) = (spread(a, &shape), spread(&b, &shape));
        let out = self.new_tensor(shape);
        Ok(self.step(out, move |arrays, out| {
            let (a, b) = (&arrays[first], &arrays[second]);
            for ((out, i), j) in out.iter_mut().zip(&in_a).zip(&in_b) {
                *out = operation(a[*i], b[*j]);
            }
        }))
    }

    fn prelu(&mut self, x: &Tensor, slope: &Tensor) -> Result<Tensor, Mistake> {
        if self.arrays[slope.data].len() != x.shape[1] {
            return Err("One slope for each channel".into());
        }
        let plane = plane(x);
        let out = self.new_tensor(x.shape.clone());
        let (from, slope) = (x.data, slope.data);
        Ok(self.step(out, move |arrays, out| {
            let channels = out.chunks_exact_mut(plane).zip(arrays[from].chunks_exact(plane));
            for ((out, x), factor) in channels.zip(&arrays[slope]) {
                for (out, value) in out.iter_mut().zip(x) {
                    *out = value.max(0.0) + factor * value.min(0.0);
                }
            }
        }))
    }

    fn reduce(&mut self, x: &Tensor, axes: &[i64], mean: bool) -> Tensor {
        let rank = x.shape.len();
        // Counted from the end when negative.
        let reduced: Vec<_> = axes.iter().map(|a| if *a < 0 { rank - size(-a) } else { size(*a) }).collect();
        let shape = x.shape.iter().enumerate().map(|(i, side)| if reduced.contains(&i) { 1 } else { *side });
        let out = self.new_tensor(shape.collect());
        let target = spread(&out, &x.shape);
        let sums: usize = out.shape.iter().product();
        #[allow(clippy::cast_precision_loss)] // A few thousands at most.
        let scale = if mean { sums as f32 / target.len() as f32 } else { 1.0 };
        let from = x.data;
        self.step(out, move |arrays, out| {
            out.fill(0.0);
            for (target, value) in target.iter().zip(&arrays[from]) {
                out[*target] += value;
            }
            for out in out {
                *out *= scale;
            }
        })
    }

    fn gather(&mut self, x: &Tensor, shape: Vec<usize>, places: Vec<usize>) -> Tensor {
        let out = self.new_tensor(shape);
        let from = x.data;
        self.step(out, move |arrays, out| {
            let x = &arrays[from];
            for (out, place) in out.iter_mut().zip(&places) {
                *out = x[*place];
            }
        })
    }

    fn slice(&mut self, x: &Tensor, starts: &[i64], ends: &[i64], axes: &[i64]) -> Result<Tensor, Mistake> {
        if starts.iter().chain(ends).any(|place| *place < 0) {
            return Err("Counted from the end".into());
        }
        let mut shape = x.shape.clone();
        let strides = strides(&x.shape);
        let mut start = 0;
        for ((axis, first), last) in axes.iter().map(|a| size(*a)).zip(starts).zip(ends) {
            start += size(*first) * strides[axis];
            shape[axis] = usize::try_from(*last).map_or(x.shape[axis], |last| last.min(x.shape[axis])) - size(*first);
        }
        let from = positions(&shape, &strides, start);
        Ok(self.gather(x, shape, from))
    }

    fn reshape(&mut self, x: &Tensor, wanted: &[i64]) -> Result<Tensor, Mistake> {
        let known: usize = wanted.iter().filter(|side| **side != -1).map(|side| size(*side)).product();
        let all: usize = x.shape.iter().product();
        self.copy(x, wanted.iter().map(|side| if *side == -1 { all / known } else { size(*side) }).collect())
    }

    /// Arrays are shared between steps, and two names for one would be read after its reuse.
    fn copy(&mut self, x: &Tensor, shape: Vec<usize>) -> Result<Tensor, Mistake> {
        if shape.iter().product::<usize>() != x.shape.iter().product() {
            return Err("Sizes".into());
        }
        let out = self.new_tensor(shape);
        let from = x.data;
        Ok(self.step(out, move |arrays, out| out.copy_from_slice(&arrays[from])))
    }

    fn concat(&mut self, node: &Node, axis: usize) -> Result<Tensor, Mistake> {
        let parts = node.inputs.iter().map(|name| self.tensor(name)).collect::<Result<Vec<_>, _>>()?;
        let mut shape = parts[0].shape.clone();
        shape[axis] = parts.iter().map(|part| part.shape[axis]).sum();
        let strides = strides(&shape);
        let mut start = 0;
        let mut places = Vec::new();
        for part in &parts {
            places.push((part.data, positions(&part.shape, &strides, start)));
            start += part.shape[axis] * strides[axis];
        }
        let out = self.new_tensor(shape);
        Ok(self.step(out, move |arrays, out| {
            for (part, targets) in &places {
                for (target, value) in targets.iter().zip(&arrays[*part]) {
                    out[*target] = *value;
                }
            }
        }))
    }

    /// Only more channels, full of zeros, after the others.
    fn pad(&mut self, x: &Tensor, pads: &[i64]) -> Result<Tensor, Mistake> {
        if pads.len() != 8 || pads.iter().enumerate().any(|(i, pad)| i != 5 && *pad != 0) {
            return Err("Other sides".into());
        }
        let mut shape = x.shape.clone();
        shape[1] += size(pads[5]);
        let out = self.new_tensor(shape);
        let from = x.data;
        Ok(self.step(out, move |arrays, out| {
            let (same, more) = out.split_at_mut(arrays[from].len());
            same.copy_from_slice(&arrays[from]);
            more.fill(0.0);
        }))
    }

    fn max_pool(&mut self, node: &Node, x: &Tensor) -> Result<Tensor, Mistake> {
        let is_two = |name| node.ints.get(name).is_some_and(|sides| *sides == [2, 2]);
        if !is_two("kernel_shape") || !is_two("strides") || node.ints.contains_key("pads") {
            return Err("Other pool".into());
        }
        let (height, width) = (x.shape[2], x.shape[3]);
        let out = self.new_tensor(vec![x.shape[0], x.shape[1], height / 2, width / 2]);
        let from = x.data;
        Ok(self.step(out, move |arrays, out| {
            let planes = out.chunks_exact_mut(height / 2 * (width / 2));
            for (out, x) in planes.zip(arrays[from].chunks_exact(height * width)) {
                for (out, rows) in out.chunks_exact_mut(width / 2).zip(x.chunks_exact(2 * width)) {
                    let (above, below) = rows.split_at(width);
                    for ((out, a), b) in out.iter_mut().zip(above.as_chunks::<2>().0).zip(below.as_chunks::<2>().0) {
                        *out = a[0].max(a[1]).max(b[0].max(b[1]));
                    }
                }
            }
        }))
    }

    fn conv(&mut self, node: &Node, x: &Tensor) -> Result<Tensor, Mistake> {
        let weight = self.tensor(&node.inputs[1])?;
        let bias = self.tensor(&node.inputs[2])?.data;
        let ints = |name: &str| node.ints.get(name).map(|v| v.iter().map(|i| size(*i)).collect::<Vec<_>>());
        let strides = ints("strides").ok_or("No strides")?;
        let pads = ints("pads").unwrap_or_else(|| vec![0; 4]);
        let groups = ints("group").ok_or("No group")?[0];
        let (channels, depth) = (weight.shape[0], weight.shape[1]);
        let kernel =
            Kernel { height: weight.shape[2], width: weight.shape[3], stride: strides[0], top: pads[0], left: pads[1] };
        if strides[1] != kernel.stride || ints("dilations").is_some_and(|sides| sides.iter().any(|side| *side != 1)) {
            return Err("Other convolution".into());
        }
        if depth * groups != x.shape[1] {
            return Err("Channels".into());
        }
        let sides = Sides {
            height: x.shape[2],
            width: x.shape[3],
            out_height: (x.shape[2] + pads[0] + pads[2] - kernel.height) / kernel.stride + 1,
            out_width: (x.shape[3] + pads[1] + pads[3] - kernel.width) / kernel.stride + 1,
        };
        let out = self.new_tensor(vec![x.shape[0], channels, sides.out_height, sides.out_width]);
        let factors = weight.data;
        if groups == 1 {
            // The points under the kernel become channels: what remains is a mix of channels.
            let is_mix = kernel.height * kernel.width * kernel.stride == 1;
            let spread = if is_mix { x.clone() } else { self.unfold(x, kernel, sides) };
            let (plane, from) = (plane(&spread), spread.data);
            return Ok(self.step(out, move |arrays, out| {
                mix(&arrays[from], &arrays[factors], &arrays[bias], plane, out);
            }));
        }
        if kernel.stride != 1 || depth != 1 || channels != groups {
            return Err("Other groups".into());
        }
        let from = x.data;
        Ok(self.step(out, move |arrays, out| {
            let planes = arrays[from].chunks_exact(sides.height * sides.width);
            let kernels = arrays[factors].chunks_exact(kernel.height * kernel.width);
            let outs = out.chunks_exact_mut(sides.out_height * sides.out_width);
            for (((out, x), factors), bias) in outs.zip(planes).zip(kernels).zip(&arrays[bias]) {
                out.fill(*bias);
                for (place, factor) in factors.iter().enumerate() {
                    kernel.rows(place, sides, |target, origin, count| {
                        for (out, value) in out[target..][..count].iter_mut().zip(&x[origin..][..count]) {
                            *out += factor * value;
                        }
                    });
                }
            }
        }))
    }

    /// One channel for each channel of `x` and each place of the kernel; zeros outside the picture.
    fn unfold(&mut self, x: &Tensor, kernel: Kernel, sides: Sides) -> Tensor {
        let places = kernel.height * kernel.width;
        let spread = self.new_tensor(vec![1, x.shape[1] * places, sides.out_height, sides.out_width]);
        let from = x.data;
        let spread = self.step(spread, move |arrays, spread| {
            spread.fill(0.0);
            let plane = sides.out_height * sides.out_width;
            let channels = spread.chunks_exact_mut(plane * places);
            for (spread, x) in channels.zip(arrays[from].chunks_exact(sides.height * sides.width)) {
                for (place, out) in spread.chunks_exact_mut(plane).enumerate() {
                    kernel.rows(place, sides, |target, origin, count| {
                        let values = x[origin..].iter().step_by(kernel.stride);
                        for (out, value) in out[target..][..count].iter_mut().zip(values) {
                            *out = *value;
                        }
                    });
                }
            }
        });
        // Read by the next step only.
        self.release(spread.data);
        spread
    }
}

#[derive(Clone, Copy)]
struct Kernel {
    height: usize,
    width: usize,
    stride: usize,
    top: usize,
    left: usize,
}

#[derive(Clone, Copy)]
struct Sides {
    height: usize,
    width: usize,
    out_height: usize,
    out_width: usize,
}

impl Kernel {
    /// For one place of the kernel: where each row of the result starts, where it is read from, and how many values.
    /// What falls outside the picture is left out: there is nothing to add there.
    fn rows(self, place: usize, sides: Sides, mut action: impl FnMut(usize, usize, usize)) {
        let (dy, dx) = (place / self.width, place % self.width);
        let first = self.left.saturating_sub(dx).div_ceil(self.stride);
        let Some(room) = (sides.width + self.left).checked_sub(dx + 1) else {
            return;
        };
        let last = sides.out_width.min(room / self.stride + 1);
        if first >= last {
            return;
        }
        for y in 0..sides.out_height {
            let Some(row) = (y * self.stride + dy).checked_sub(self.top).filter(|row| *row < sides.height) else {
                continue;
            };
            let origin = row * sides.width + first * self.stride + dx - self.left;
            action(y * sides.out_width + first, origin, last - first);
        }
    }
}

/// Each point of `out` is a mix of the channels of the same point: nearly all the time is spent here.
fn mix(x: &[f32], weight: &[f32], bias: &[f32], plane: usize, out: &mut [f32]) {
    let sources = weight.len() / bias.len();
    for start in (0..plane).step_by(PIECE) {
        let count = PIECE.min(plane - start);
        let piece = |source: usize| &x[source * plane + start..][..count];
        for (channel, (row, bias)) in weight.chunks_exact(sources).zip(bias).enumerate() {
            let out = &mut out[channel * plane + start..][..count];
            out.fill(*bias);
            let (fours, rest) = row.as_chunks::<4>();
            for (four, [a, b, c, d]) in fours.iter().enumerate() {
                let (first, second) = (piece(four * 4), piece(four * 4 + 1));
                let (third, fourth) = (piece(four * 4 + 2), piece(four * 4 + 3));
                for i in 0..count {
                    out[i] = out[i] + a * first[i] + b * second[i] + c * third[i] + d * fourth[i];
                }
            }
            for (source, factor) in rest.iter().enumerate() {
                for (out, value) in out.iter_mut().zip(piece(fours.len() * 4 + source)) {
                    *out += factor * value;
                }
            }
        }
    }
}

/// Of one channel, when the shape is batch, channels, height, width.
fn plane(x: &Tensor) -> usize {
    x.shape[2] * x.shape[3]
}

fn strides(shape: &[usize]) -> Vec<usize> {
    let mut strides = vec![1; shape.len()];
    for axis in (1..shape.len()).rev() {
        strides[axis - 1] = strides[axis] * shape[axis];
    }
    strides
}

/// Where each value of `shape` is found, one step along an axis being a jump of its stride.
fn positions(shape: &[usize], strides: &[usize], start: usize) -> Vec<usize> {
    let mut positions = vec![start];
    for (side, stride) in shape.iter().zip(strides) {
        positions = positions.iter().flat_map(|before| (0..*side).map(move |i| before + i * stride)).collect();
    }
    positions
}

/// Where each value of `shape` is found in `x`, whose sides of 1 are repeated.
fn spread(x: &Tensor, shape: &[usize]) -> Vec<usize> {
    let mut jumps = vec![0; shape.len() - x.shape.len()];
    jumps.extend(strides(&x.shape).iter().zip(&x.shape).map(|(stride, side)| if *side == 1 { 0 } else { *stride }));
    positions(shape, &jumps, 0)
}

/// The shape of a result where the sides of 1 are repeated.
fn common(a: &[usize], b: &[usize]) -> Result<Vec<usize>, Mistake> {
    let rank = a.len().max(b.len());
    let side = |shape: &[usize], axis: usize| (axis + shape.len()).checked_sub(rank).map_or(1, |axis| shape[axis]);
    (0..rank)
        .map(|axis| match (side(a, axis), side(b, axis)) {
            (first, second) if first == second || second == 1 => Ok(first),
            (1, second) => Ok(second),
            (first, second) => Err(format!("Sides {first} and {second}")),
        })
        .collect()
}
