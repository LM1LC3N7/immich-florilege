//! The two face models of Florilège, for a browser: `faces/Network.kt` is what the phone runs, and this is its twin.
//!
//! A browser compiles Kotlin without the vector instructions that Android finds by itself: there it is ten times slower.

mod model;
mod network;

pub use model::Model;
pub use network::Network;

/// Room for what the page has to give: a file, or the sides of the input.
#[unsafe(no_mangle)]
pub extern "C" fn room(words: usize) -> *mut u32 {
    Box::leak(vec![0_u32; words].into_boxed_slice()).as_mut_ptr()
}

/// A network ready to run, or null when the model is not one of those that it knows. Takes both rooms back.
///
/// # Safety
/// `file` and `shape` come from [`room`], for as many words as it takes to hold `size` bytes and for `rank` words.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn load(file: *mut u32, size: usize, shape: *mut u32, rank: usize) -> *mut Network {
    // SAFETY: the caller promises both.
    let (file, shape) = unsafe {
        (
            Box::from_raw(std::ptr::slice_from_raw_parts_mut(file, size.div_ceil(4))),
            Box::from_raw(std::ptr::slice_from_raw_parts_mut(shape, rank)),
        )
    };
    // The memory of WebAssembly is little endian: so are these bytes, as they were written.
    let bytes: Vec<u8> = file.iter().flat_map(|word| word.to_le_bytes()).take(size).collect();
    let shape: Vec<usize> = shape.iter().map(|side| *side as usize).collect();
    Model::parse(&bytes)
        .and_then(|model| Network::new(model, &shape))
        .map_or(std::ptr::null_mut(), |network| Box::into_raw(Box::new(network)))
}

/// Where to write what the network reads.
///
/// # Safety
/// `network` comes from [`load`], and is not null.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn input(network: *mut Network) -> *mut f32 {
    // SAFETY: the caller promises it, and WebAssembly has one thread.
    unsafe { &mut *network }.input().as_mut_ptr()
}

/// Where to read what the network wrote.
///
/// # Safety
/// As for [`input`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn output(network: *mut Network, index: usize) -> *const f32 {
    // SAFETY: as above.
    unsafe { &*network }.output(index).as_ptr()
}

/// How many values there are at [`output`].
///
/// # Safety
/// As for [`input`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn output_size(network: *mut Network, index: usize) -> usize {
    // SAFETY: as above.
    unsafe { &*network }.output(index).len()
}

/// # Safety
/// As for [`input`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn run(network: *mut Network) {
    // SAFETY: as above.
    unsafe { &mut *network }.run();
}
