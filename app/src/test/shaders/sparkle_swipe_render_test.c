#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <assert.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
static char *readall(const char *path) {
  FILE *f = fopen(path, "rb");
  assert(f);
  fseek(f, 0, SEEK_END);
  long n = ftell(f);
  rewind(f);
  char *s = calloc(n + 1, 1);
  fread(s, 1, n, f);
  fclose(f);
  return s;
}
static GLuint shader(GLenum type, const char *path) {
  GLuint s = glCreateShader(type);
  const char *t = readall(path);
  glShaderSource(s, 1, &t, 0);
  glCompileShader(s);
  int ok;
  glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
  if (!ok) {
    char l[8192];
    glGetShaderInfoLog(s, sizeof(l), 0, l);
    puts(l);
    exit(1);
  }
  return s;
}
static const char *shaderDirectory;
static GLuint program(const char *name) {
  char v[4096], f[4096];
  snprintf(v, sizeof(v), "%s/%s.vert", shaderDirectory, name);
  snprintf(f, sizeof(f), "%s/%s.frag", shaderDirectory, name);
  GLuint p = glCreateProgram();
  glAttachShader(p, shader(GL_VERTEX_SHADER, v));
  glAttachShader(p, shader(GL_FRAGMENT_SHADER, f));
  glLinkProgram(p);
  int ok;
  glGetProgramiv(p, GL_LINK_STATUS, &ok);
  if (!ok) {
    char log[8192];
    glGetProgramInfoLog(p, sizeof(log), 0, log);
    puts(log);
    exit(1);
  }
  return p;
}
static void f1(GLuint p, const char *n, float x) {
  glUniform1f(glGetUniformLocation(p, n), x);
}
static GLuint tex(unsigned char r, unsigned char g, unsigned char b,
                  unsigned char a) {
  GLuint t;
  glGenTextures(1, &t);
  glBindTexture(GL_TEXTURE_2D, t);
  unsigned char c[] = {r, g, b, a};
  glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
               c);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
  return t;
}
static void pixel(int x, int y, unsigned char *r) {
  glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, r);
}
int main(int argc, char **argv) {
  assert(argc == 2);
  shaderDirectory = argv[1];
  EGLDisplay d = eglGetDisplay(EGL_DEFAULT_DISPLAY);
  assert(eglInitialize(d, 0, 0));
  assert(eglBindAPI(EGL_OPENGL_ES_API));
  EGLint attrs[] = {EGL_SURFACE_TYPE,
                    EGL_PBUFFER_BIT,
                    EGL_RENDERABLE_TYPE,
                    EGL_OPENGL_ES2_BIT,
                    EGL_RED_SIZE,
                    8,
                    EGL_GREEN_SIZE,
                    8,
                    EGL_BLUE_SIZE,
                    8,
                    EGL_ALPHA_SIZE,
                    8,
                    EGL_NONE};
  EGLConfig cfg;
  int n;
  assert(eglChooseConfig(d, attrs, &cfg, 1, &n) && n);
  EGLint sa[] = {EGL_WIDTH, 256, EGL_HEIGHT, 256, EGL_NONE},
         ca[] = {EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE};
  EGLSurface surf = eglCreatePbufferSurface(d, cfg, sa);
  EGLContext ctx = eglCreateContext(d, cfg, EGL_NO_CONTEXT, ca);
  assert(eglMakeCurrent(d, surf, surf, ctx));
  printf("Renderer: %s\n", glGetString(GL_RENDERER));

  GLuint p = program("swipe");
  glUseProgram(p);
  float q[] = {-1, -1, 0, 0, 1, 1, -1, 0, 1, 1, -1, 1, 0, 0, 0, 1, 1, 0, 1, 0};
  int a = glGetAttribLocation(p, "a_Position"),
      b = glGetAttribLocation(p, "a_TexCoord");
  glVertexAttribPointer(a, 3, GL_FLOAT, 0, 20, q);
  glEnableVertexAttribArray(a);
  glVertexAttribPointer(b, 2, GL_FLOAT, 0, 20, q + 3);
  glEnableVertexAttribArray(b);
  glUniform4f(glGetUniformLocation(p, "u_UvTransformCurrent"), 1, 1, 0, 0);
  glUniform4f(glGetUniformLocation(p, "u_UvTransformNext"), 1, 1, 0, 0);
  glActiveTexture(GL_TEXTURE0);
  tex(51, 102, 153, 255);
  glUniform1i(glGetUniformLocation(p, "u_TextureCurrent"), 0);
  glActiveTexture(GL_TEXTURE1);
  tex(204, 51, 26, 255);
  glUniform1i(glGetUniformLocation(p, "u_TextureNext"), 1);
  float identity[] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  glUniformMatrix4fv(glGetUniformLocation(p, "u_ColorMatrix"), 1, 0, identity);
  glUniform4f(glGetUniformLocation(p, "u_ColorOffset"), 0, 0, 0, 0);
  f1(p, "u_GlobalAlpha", 1);
  f1(p, "u_Time", .7);
  f1(p, "u_Density", 2);
  glUniform2f(glGetUniformLocation(p, "u_Size"), 256, 256);
  glUniform3f(glGetUniformLocation(p, "u_Accent"), .35, .44, .52);
  glViewport(0, 0, 256, 256);
  unsigned char c[4];
  f1(p, "u_Progress", 0);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  for (int y = 0; y < 256; y += 51)
    for (int x = 0; x < 256; x += 51) {
      pixel(x, y, c);
      assert(abs(c[0] - 51) <= 1 && abs(c[1] - 102) <= 1 &&
             abs(c[2] - 153) <= 1);
    }
  puts("PASS: progress zero contains only the old image");
  f1(p, "u_Progress", 1);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  for (int y = 0; y < 256; y += 51)
    for (int x = 0; x < 256; x += 51) {
      pixel(x, y, c);
      assert(abs(c[0] - 204) <= 1 && abs(c[1] - 51) <= 1 &&
             abs(c[2] - 26) <= 1);
    }
  puts("PASS: progress one contains only the new image, including all corners");
  f1(p, "u_Progress", .5);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  pixel(25, 230, c);
  assert(abs(c[0] - 51) <= 1 && abs(c[2] - 153) <= 1);
  pixel(230, 25, c);
  assert(abs(c[0] - 204) <= 1 && abs(c[2] - 26) <= 1);
  puts("PASS: diagonal swipe reveals bottom-right before top-left");
  unsigned char first[256 * 256 * 4], second[256 * 256 * 4];
  glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, first);
  f1(p, "u_Time", 3.1);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, second);
  int changes = 0, outside = 0;
  for (int y = 0; y < 256; y++)
    for (int x = 0; x < 256; x++) {
      int i = (y * 256 + x) * 4, changed = 0;
      for (int ch = 0; ch < 4; ch++)
        if (first[i + ch] != second[i + ch])
          changed = 1;
      if (changed) {
        changes++;
        float axis = ((x + .5f) / 256 + 1 - (y + .5f) / 256) * .5f;
        if (fabsf(axis - .5f) > .101f)
          outside++;
      }
    }
  assert(changes > 100 && outside == 0);
  puts("PASS: sparkles shimmer over time only along the moving boundary");
  glUniform4f(glGetUniformLocation(p, "u_UvTransformCurrent"), .5, .25, .25,
              .375);
  glUniform4f(glGetUniformLocation(p, "u_UvTransformNext"), .2, .8, .1, .1);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, first);
  for (int i = 0; i < 256 * 256 * 4; i++)
    assert(first[i] == second[i]);
  puts("PASS: sparkle size and swipe geometry stay fixed when background crops "
       "change");
  f1(p, "u_Progress", 1);
  f1(p, "u_GlobalAlpha", .5);
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  pixel(128, 128, c);
  assert(abs(c[0] - 102) <= 1 && abs(c[1] - 26) <= 1 && abs(c[2] - 13) <= 1 &&
         abs(c[3] - 128) <= 1);
  puts("PASS: global opacity preserves premultiplied alpha");
  assert(glGetError() == GL_NO_ERROR);
  puts("PASS: GLES shader compile/link and rendering produced no GL errors");
  p = program("composite");
  glUseProgram(p);
  a = glGetAttribLocation(p, "a_Position");
  b = glGetAttribLocation(p, "a_TexCoord");
  glVertexAttribPointer(a, 3, GL_FLOAT, 0, 20, q);
  glEnableVertexAttribArray(a);
  glVertexAttribPointer(b, 2, GL_FLOAT, 0, 20, q + 3);
  glEnableVertexAttribArray(b);
  glUniform4f(glGetUniformLocation(p, "u_UvTransformCurrent"), 1, 1, 0, 0);
  glUniform4f(glGetUniformLocation(p, "u_UvTransformNext"), 1, 1, 0, 0);
  glUniform1i(glGetUniformLocation(p, "u_TextureCurrent"), 0);
  glUniform1i(glGetUniformLocation(p, "u_TextureNext"), 1);
  glActiveTexture(GL_TEXTURE2);
  tex(240, 10, 20, 255);
  glUniform1i(glGetUniformLocation(p, "u_BlurredBackground"), 2);
  glUniformMatrix4fv(glGetUniformLocation(p, "u_ColorMatrix"), 1, 0, identity);
  f1(p, "u_GlobalAlpha", 1);
  f1(p, "u_HasBlur", 1);
  f1(p, "u_aspectRatio", 1);
  f1(p, "u_pixelDensity", 1);
  f1(p, "u_gridNum", 2);
  glUniform2f(glGetUniformLocation(p, "u_screenSize"), 256, 256);
  // Deliberately different sharp/blurred textures expose an instant buffer swap.
  for (int frame = 0; frame < 2; frame++) {
    f1(p, "u_Alpha", frame * .001f);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    for (int y = 0; y < 256; y += 51)
      for (int x = 0; x < 256; x += 51) {
        pixel(x, y, c);
        assert(abs(c[0] - 51) <= 1 && abs(c[1] - 102) <= 1 &&
               abs(c[2] - 153) <= 1);
      }
  }
  assert(glGetError() == GL_NO_ERROR);
  puts("PASS: composite starts with the sharp old image and blends blur continuously");
  eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
  eglDestroyContext(d, ctx);
  eglDestroySurface(d, surf);
  eglTerminate(d);
  return 0;
}
