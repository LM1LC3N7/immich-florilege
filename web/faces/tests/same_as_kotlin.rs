//! The values that `faces/Network.kt` gives for the same input, itself checked against ONNX Runtime.

use florilege_faces::{Model, Network};

fn check(name: &str, shape: &[usize], value: impl Fn(usize) -> f32, expected: &str, tolerance: f32) {
    let file = std::fs::read(format!("../../faces/src/main/resources/co/milcent/florilege/faces/{name}")).unwrap();
    let mut network = Network::new(Model::parse(&file).unwrap(), shape).unwrap();
    // Several times: what a run leaves in the shared arrays must not change the next one.
    for _ in 0..3 {
        for (i, input) in network.input().iter_mut().enumerate() {
            *input = value(i);
        }
        network.run();
        let mut checked = 0;
        for line in expected.lines() {
            let mut words = line.split(' ');
            let mut next = || words.next().unwrap();
            let (output, index): (usize, usize) = (next().parse().unwrap(), next().parse().unwrap());
            let expected: f32 = next().parse().unwrap();
            let found = network.output(output)[index];
            assert!((expected - found).abs() <= tolerance, "{name} {output} {index}: {expected}, not {found}");
            checked += 1;
        }
        assert!(checked > 50);
    }
}

#[test]
fn points() {
    let value = |i: usize| f32::from(u16::try_from(i * 7919 % 1000).unwrap()) / 1000.0;
    check("face_landmarks_detector.onnx", &[1, 256, 256, 3], value, include_str!("points.txt"), 1e-3);
}

#[test]
fn expressions() {
    let value = |i: usize| 200.0 + f32::from(u16::try_from(i * 7919 % 300).unwrap());
    check("face_blendshapes.onnx", &[1, 146, 2], value, include_str!("expressions.txt"), 1e-5);
}

#[test]
fn a_damaged_file_is_refused() {
    let file =
        std::fs::read("../../faces/src/main/resources/co/milcent/florilege/faces/face_blendshapes.onnx").unwrap();
    assert!(Model::parse(&file[..file.len() / 2]).is_err());
}
