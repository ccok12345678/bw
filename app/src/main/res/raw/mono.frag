#version 300 es
precision highp float;
in vec2 position;
out vec4 color;
uniform sampler2D source;
uniform vec2 origin, axisX, axisY;
uniform vec4 region; // tile offset and extent in the full photograph
uniform int preset;
uniform vec4 tones;  // exposure in stops, contrast, highlights, shadows
uniform vec2 ends;   // whites, blacks
uniform vec3 detail; // sharpening, grain, vignette

float luminance(vec2 uv, vec3 weights) {
    return dot(texture(source, uv).rgb, weights);
}

float noise(vec2 pixel) {
    vec3 p = fract(pixel.xyx * vec3(.1031, .1030, .0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z) - .5;
}

void main() {
    vec2 uv = origin + axisX * position.x + axisY * position.y;
    vec2 photo = region.xy + region.zw * position;
    vec3 weights = vec3(.2126, .7152, .0722);
    float slope = 1., lift = 0., sharp = detail.x, grain = detail.y, vignette = detail.z;
    if (preset == 1) { // Noir
        weights = vec3(.42, .54, .04);
        slope = 1.48; lift = -.055; vignette += .26;
    } else if (preset == 2) { // Soft
        weights = vec3(.46, .43, .11);
        slope = .81; lift = .045;
    } else if (preset == 3) { // Film
        weights = vec3(.32, .55, .13);
        slope = 1.12; grain += .38; vignette += .12;
    } else if (preset == 4) { // Fade
        slope = .76; lift = .028;
    } else if (preset == 5) { // Street
        weights = vec3(.24, .73, .03);
        slope = 1.25; sharp += .58;
    }
    float l = luminance(uv, weights);
    if (sharp > 0.) {
        vec2 stepUV = 1. / vec2(textureSize(source, 0));
        float neighbors = luminance(uv + vec2(stepUV.x, 0.), weights)
                        + luminance(uv - vec2(stepUV.x, 0.), weights)
                        + luminance(uv + vec2(0., stepUV.y), weights)
                        + luminance(uv - vec2(0., stepUV.y), weights);
        l += min(sharp, 1.5) * (l - .25 * neighbors);
    }
    // Apply exposure before clipping the preset, allowing recovery of detail.
    l = l * exp2(tones.x / 2.2);
    l = (l - .5) * slope * (1. + tones.y * .92) + .5 + lift;
    float mask = clamp(l, 0., 1.);
    l += .35 * tones.z * smoothstep(.35, 1., mask);
    l += .35 * tones.w * (1. - smoothstep(0., .65, mask));
    l += .25 * (ends.x * pow(mask, 4.) + ends.y * pow(1. - mask, 4.));
    vec2 radius = (photo - .5) * 2.;
    l *= 1. - .85 * min(vignette, 1.) * smoothstep(.12, 2., dot(radius, radius));
    l += min(grain, 1.) * .18 * noise(floor(photo * 2048.));
    color = vec4(vec3(clamp(l, 0., 1.)), 1.);
}
