// Run the app's actual shader on a headless ES 3 context.
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <cassert>
#include <fstream>
#include <iostream>
#include <vector>
#include <array>
#include <set>

using Pixel = std::array<unsigned char, 4>;
constexpr int W = 64, H = 32;
using Image = std::vector<Pixel>;

GLuint shader(GLenum type, const char* file) {
    std::ifstream stream(file);
    assert(stream);
    std::string src((std::istreambuf_iterator<char>(stream)), {});
    const char* source = src.c_str();
    GLuint id = glCreateShader(type);
    glShaderSource(id, 1, &source, nullptr);
    glCompileShader(id);
    GLint ok = 0;
    glGetShaderiv(id, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[2048];
        glGetShaderInfoLog(id, sizeof log, nullptr, log);
        std::cerr << log << std::endl;
        std::abort();
    }
    return id;
}

int main() {
    auto display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    assert(eglInitialize(display, nullptr, nullptr));
    EGLint spec[] = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                     EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
    EGLConfig config;
    EGLint count;
    assert(eglChooseConfig(display, spec, &config, 1, &count) && count);
    EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    auto context = eglCreateContext(display, config, EGL_NO_CONTEXT, version);
    EGLint size[] = {EGL_WIDTH, W, EGL_HEIGHT, H, EGL_NONE};
    auto surface = eglCreatePbufferSurface(display, config, size);
    assert(eglMakeCurrent(display, surface, surface, context));
    std::cout << glGetString(GL_RENDERER) << std::endl;
    GLuint program = glCreateProgram();
    glAttachShader(program, shader(GL_VERTEX_SHADER, "app/src/main/res/raw/quad.vert"));
    glAttachShader(program, shader(GL_FRAGMENT_SHADER, "app/src/main/res/raw/mono.frag"));
    glLinkProgram(program);
    glUseProgram(program);
    glDisable(GL_DITHER);
    GLuint texture;
    glGenTextures(1, &texture);
    glBindTexture(GL_TEXTURE_2D, texture);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    Image input(W * H);
    for (int i = 0; i < W * H; ++i) {
        input[i] = {static_cast<unsigned char>(i * 17), static_cast<unsigned char>(i * 31),
                    static_cast<unsigned char>(i / 8), 255};
    }
    input[0] = {255, 0, 0, 255};
    input[1] = {0, 255, 0, 255};
    input[2] = {0, 0, 255, 255};
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, W, H, 0, GL_RGBA, GL_UNSIGNED_BYTE, input.data());
    auto loc = [&](auto name) {
        auto value = glGetUniformLocation(program, name);
        assert(value >= 0);
        return value;
    };
    auto render = [&](int preset, int adjustment = -1, float value = 0.f,
                      bool screen = false, float left = 0.f, float width = 1.f) {
        float controls[9] = {};
        if (adjustment >= 0) controls[adjustment] = value;
        glUniform1i(loc("preset"), preset);
        glUniform1i(loc("screen"), screen);
        glUniform2f(loc("origin"), left, 0);
        glUniform2f(loc("axisX"), width, 0);
        glUniform2f(loc("axisY"), 0, 1);
        glUniform4f(loc("region"), left, 0, width, 1);
        glUniform4fv(loc("tones"), 1, controls);
        glUniform2fv(loc("ends"), 1, controls + 4);
        glUniform3fv(loc("detail"), 1, controls + 6);
        const int w = int(W * width);
        glViewport(0, 0, w, H);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        Image pixels(w * H);
        glReadPixels(0, 0, w, H, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
        assert(glGetError() == GL_NO_ERROR);
        for (auto p : pixels) assert(p[0] == p[1] && p[1] == p[2] && p[3] == 255);
        return pixels;
    };
    auto classic = render(0);
    assert(classic[0][0] == 54 && classic[1][0] == 182 && classic[2][0] == 18);
    std::set<Image> results;
    for (int p = 0; p < 6; p++) {
        auto full = render(p);
        results.insert(full);
        auto preview = render(p, -1, 0, true);
        auto left = render(p, -1, 0, false, 0, .5f);
        auto right = render(p, -1, 0, false, .5f, .5f);
        for (int y = 0; y < H; ++y) for (int x = 0; x < W; ++x) {
            auto pixel = full[y * W + x];
            assert(pixel == preview[(H - y - 1) * W + x]);
            assert(pixel == (x < W / 2 ? left : right)[y * W / 2 + x % (W / 2)]);
        }
    }
    assert(results.size() == 6);
    for (int i = 0; i < 9; i++) {
        assert(render(0, i, 1) != classic);
        if (i < 6) assert(render(0, i, -1) != classic);
    }
    auto darker = render(0, 0, -3);
    auto brighter = render(0, 0, 3);
    for (int i = 0; i < W * H; ++i)
        assert(darker[i] <= classic[i] && classic[i] <= brighter[i]);
    std::cout << "PASS: grayscale, 6 presets, 9 adjustments, exposure, preview orientation, split rendering\n";
    eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroySurface(display, surface);
    eglDestroyContext(display, context);
    eglTerminate(display);
}
