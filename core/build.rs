// Kompiliert das Protobuf-Schema mit protox (reines Rust, kein protoc nötig).
fn main() {
    println!("cargo:rerun-if-changed=proto/envelope.proto");
    let fds = protox::compile(["proto/envelope.proto"], ["proto"]).expect("proto kompilieren");
    prost_build::Config::new()
        .compile_fds(fds)
        .expect("prost-Code erzeugen");
}
