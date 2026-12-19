attribute vec4 position;
varying highp vec2 uv;
void main() {
    gl_Position = position;
    uv = position.xy * 0.5 + 0.5;
}
