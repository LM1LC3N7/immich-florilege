//! The part of an ONNX file that [`crate::network`] needs, as `Model.kt` reads it.

use std::collections::HashMap;

/// Said to whoever builds the application: the models are ours, none is ever given by the person.
pub type Mistake = String;

const FLOAT: i64 = 1;
const INT64: i64 = 7;
const FLOAT16: i64 = 10;

#[derive(Default)]
pub struct Node {
    pub kind: String,
    pub inputs: Vec<String>,
    pub outputs: Vec<String>,
    pub ints: HashMap<String, Vec<i64>>,
}

/// Either `floats`, or `integers` for what describes a shape.
#[derive(Default)]
pub struct Weight {
    pub shape: Vec<usize>,
    pub floats: Vec<f32>,
    pub integers: Vec<i64>,
}

#[derive(Default)]
pub struct Model {
    pub nodes: Vec<Node>,
    pub weights: HashMap<String, Weight>,
    pub input: String,
    pub outputs: Vec<String>,
}

impl Model {
    /// Field numbers from onnx.proto, which never change.
    ///
    /// # Errors
    /// The file is cut short, or holds what the two models do not.
    pub fn parse(file: &[u8]) -> Result<Self, Mistake> {
        let mut model = Self::default();
        let mut inputs = Vec::new();
        for (_, graph) in fields(file)?.into_iter().filter(|(field, _)| *field == 7) {
            for (field, value) in fields(graph.bytes()?)? {
                match field {
                    1 => model.nodes.push(node(value.bytes()?)?),
                    5 => {
                        let (name, weight) = weight(value.bytes()?)?;
                        model.weights.insert(name, weight);
                    }
                    11 => inputs.push(name(value.bytes()?)?),
                    12 => model.outputs.push(name(value.bytes()?)?),
                    _ => {}
                }
            }
        }
        inputs.retain(|name| !model.weights.contains_key(name));
        model.input = inputs.pop().ok_or("No input")?;
        Ok(model)
    }
}

fn name(message: &[u8]) -> Result<String, Mistake> {
    let found = fields(message)?.into_iter().find(|(field, _)| *field == 1);
    found.ok_or("No name")?.1.text()
}

fn node(message: &[u8]) -> Result<Node, Mistake> {
    let mut node = Node::default();
    for (field, value) in fields(message)? {
        match field {
            1 => node.inputs.push(value.text()?),
            2 => node.outputs.push(value.text()?),
            4 => node.kind = value.text()?,
            5 => {
                let mut name = String::new();
                let mut values = Vec::new();
                for (field, value) in fields(value.bytes()?)? {
                    match field {
                        1 => name = value.text()?,
                        3 | 8 => values.extend(value.integers()?),
                        _ => {}
                    }
                }
                node.ints.insert(name, values);
            }
            _ => {}
        }
    }
    Ok(node)
}

fn weight(message: &[u8]) -> Result<(String, Weight), Mistake> {
    let mut weight = Weight::default();
    let (mut name, mut kind, mut raw) = (String::new(), 0, &[][..]);
    for (field, value) in fields(message)? {
        match field {
            1 => weight.shape.extend(value.integers()?.into_iter().map(size)),
            2 => kind = value.integers()?.first().copied().unwrap_or(0),
            8 => name = value.text()?,
            9 => raw = value.bytes()?,
            _ => {}
        }
    }
    match kind {
        FLOAT => weight.floats = numbers(raw, f32::from_le_bytes),
        FLOAT16 => weight.floats = numbers(raw, |b| half(u16::from_le_bytes(b))),
        INT64 => weight.integers = numbers(raw, i64::from_le_bytes),
        _ => return Err(format!("Type {kind} of {name}")),
    }
    let count = weight.floats.len() + weight.integers.len();
    if count != weight.shape.iter().product::<usize>() {
        return Err(format!("Size of {name}"));
    }
    Ok((name, weight))
}

/// Shapes are small and positive.
pub fn size(value: i64) -> usize {
    usize::try_from(value).unwrap_or(0)
}

fn numbers<const N: usize, T>(raw: &[u8], read: impl Fn([u8; N]) -> T) -> Vec<T> {
    raw.as_chunks::<N>().0.iter().map(|bytes| read(*bytes)).collect()
}

/// A number written on 16 bits.
fn half(bits: u16) -> f32 {
    let (sign, exponent, fraction) = (u32::from(bits >> 15), u32::from(bits >> 10 & 0x1F), bits & 0x3FF);
    if exponent == 0 {
        // Dividing by a power of two is exact.
        let value = f32::from(fraction) / 16_777_216.0;
        return if sign == 1 { -value } else { value };
    }
    f32::from_bits(sign << 31 | (exponent + 112) << 23 | u32::from(fraction) << 13)
}

/// What Protocol Buffers put in a numbered field.
enum Value<'a> {
    Number(i64),
    Bytes(&'a [u8]),
    Skipped,
}

impl<'a> Value<'a> {
    fn bytes(&self) -> Result<&'a [u8], Mistake> {
        if let Self::Bytes(bytes) = self { Ok(bytes) } else { Err("Not a run of bytes".into()) }
    }

    fn text(&self) -> Result<String, Mistake> {
        String::from_utf8(self.bytes()?.to_vec()).map_err(|e| e.to_string())
    }

    /// One number, or several in a row.
    fn integers(&self) -> Result<Vec<i64>, Mistake> {
        if let Self::Number(number) = self {
            return Ok(vec![*number]);
        }
        let mut rest = self.bytes()?;
        let mut numbers = Vec::new();
        while !rest.is_empty() {
            numbers.push(number(&mut rest)?);
        }
        Ok(numbers)
    }
}

fn fields(mut rest: &[u8]) -> Result<Vec<(i64, Value<'_>)>, Mistake> {
    let mut fields = Vec::new();
    while !rest.is_empty() {
        let key = number(&mut rest)?;
        let value = match key & 7 {
            0 => Value::Number(number(&mut rest)?),
            1 => skip(&mut rest, 8)?,
            2 => {
                let size = size(number(&mut rest)?);
                Value::Bytes(take(&mut rest, size)?)
            }
            5 => skip(&mut rest, 4)?,
            wire => return Err(format!("Wire type {wire}")),
        };
        fields.push((key >> 3, value));
    }
    Ok(fields)
}

fn skip<'a>(rest: &mut &'a [u8], size: usize) -> Result<Value<'a>, Mistake> {
    take(rest, size).map(|_| Value::Skipped)
}

fn take<'a>(rest: &mut &'a [u8], size: usize) -> Result<&'a [u8], Mistake> {
    let (part, after) = rest.split_at_checked(size).ok_or("Cut short")?;
    *rest = after;
    Ok(part)
}

fn number(rest: &mut &[u8]) -> Result<i64, Mistake> {
    let mut value = 0;
    for shift in (0..64).step_by(7) {
        let byte = take(rest, 1)?[0];
        value |= i64::from(byte & 0x7F) << shift;
        if byte < 0x80 {
            return Ok(value);
        }
    }
    Err("Number too long".into())
}
