precision highp float;
varying highp vec2 uv;
uniform sampler2D sourceFrame;
uniform sampler2D curveTable;
uniform vec2 frameSize;
uniform vec4 row0, row1, row2;
uniform vec3 darkTint, lightTint;
uniform vec4 adjust;
uniform float vignette;
uniform vec4 region, focus;
uniform int neutral;

vec3 grade(vec3 rgb) {
    vec4 src = vec4(rgb, 1.0);
    vec3 levels = clamp(vec3(dot(src,row0), dot(src,row1), dot(src,row2)), 0.0, 1.0);
    vec3 x = (levels * 255.0 + 0.5) / 256.0;
    vec3 c = vec3(texture2D(curveTable, vec2(x.r,0.5)).r,
                  texture2D(curveTable, vec2(x.g,0.5)).g,
                  texture2D(curveTable, vec2(x.b,0.5)).b);
    float y = dot(c, vec3(0.299,0.587,0.114));
    c += adjust.x * (1.0-y) * (1.0-y) + adjust.y * y * y;
    return clamp(c + mix(darkTint,lightTint,y), 0.0, 1.0);
}

void main() {
    vec4 src = texture2D(sourceFrame, uv);
    if (neutral == 1) {
        gl_FragColor = src;
        return;
    }
    vec3 c = grade(src.rgb);
    vec2 px = 1.0 / frameSize;
    if (adjust.w > 0.0) {
        vec3 neighbors = grade(texture2D(sourceFrame, uv + vec2(px.x,0.0)).rgb)
                       + grade(texture2D(sourceFrame, uv - vec2(px.x,0.0)).rgb)
                       + grade(texture2D(sourceFrame, uv + vec2(0.0,px.y)).rgb)
                       + grade(texture2D(sourceFrame, uv - vec2(0.0,px.y)).rgb);
        c += (c - neighbors * 0.25) * adjust.w;
    }
    if (focus.x > 0.0) {
        vec2 d = (vec2(uv.x,1.0-uv.y) - region.xy) * frameSize / min(frameSize.x,frameSize.y);
        float dist = focus.y > 0.5 ? length(d) : abs(dot(d,focus.zw));
        float weight = focus.x * smoothstep(region.z,region.w,dist);
        if (weight > 0.0) {
            vec3 sum = src.rgb;
            // Fixed spiral taps avoid dynamically sized loops on GLES 2 hardware.
            for (int i = 1; i <= 16; ++i) {
                float a = float(i) * 2.399963;
                vec2 stepUv = vec2(cos(a), sin(a)) * sqrt(float(i)) * (1.0 + focus.x * 3.0) * px;
                sum += texture2D(sourceFrame, uv + stepUv).rgb;
            }
            c = mix(c, grade(sum / 17.0), weight);
        }
    }
    if (adjust.z > 0.0) {
        float grain = fract(sin(dot(floor(gl_FragCoord.xy), vec2(12.9898,78.233))) * 43758.5453);
        c += (grain - 0.5) * adjust.z;
    }
    float radius = length((uv - 0.5) * frameSize) / (max(frameSize.x,frameSize.y) * 0.72);
    float shade = 0.5 * (clamp((radius-0.45)/0.33,0.0,1.0) + clamp((radius-0.78)/0.22,0.0,1.0));
    gl_FragColor = vec4(clamp(c,0.0,1.0) * (1.0 - vignette * shade),src.a);
}
