#!/usr/bin/env python3
"""Run with Python 3; requires cc, glslangValidator, EGL and GLES2 development libraries."""
import os
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
VIEW = ROOT / 'app/src/main/java/com/nxd1frnt/clockdesk2/ui/view'


def shader_literal(source, pattern):
    match = re.search(pattern + r'\s*=\s*"""([\s\S]*?)"""', source)
    if match is None:
        raise RuntimeError(f'Shader source not found: {pattern}')
    return match[1]


def main():
    # Resource arrays must keep matching positions in every supported translation.
    values = ET.parse(ROOT / 'app/src/main/res/values/strings.xml').getroot()
    keys = [item.text for item in values.find("string-array[@name='graphics_transition_style_values']")]
    assert keys.count('sparkle_swipe') == 1
    for locale in ('values', 'values-ru', 'values-uk'):
        resources = ET.parse(ROOT / f'app/src/main/res/{locale}/strings.xml').getroot()
        entries = resources.find("string-array[@name='graphics_transition_style_entries']")
        assert len(entries) == len(keys), f'Mismatched transition choices: {locale}'
    print('PASS: localized transition choices match preference values', flush=True)
    vertex = shader_literal((VIEW / 'DynamicBackgroundView.kt').read_text(), r'val vertexShader')
    fragment = shader_literal((VIEW / 'SparkleSwipeEffect.kt').read_text(), r'const val FRAGMENT_SHADER')
    with tempfile.TemporaryDirectory(prefix='clockdesk-swipe-') as directory:
        folder = Path(directory)
        (folder / 'swipe.vert').write_text(vertex)
        (folder / 'swipe.frag').write_text(fragment)
        subprocess.run(['glslangValidator', '-l', str(folder / 'swipe.vert'), str(folder / 'swipe.frag')], check=True)
        source = (VIEW / 'DynamicBackgroundView.kt').read_text()
        composite = re.search(
            r'const val COMPOSITE_LOADING_FRAGMENT_SHADER\s*=\s*"""([\s\S]*?)"""'
            r'\s*\+\s*GLSL_COMPOSITE_SIMPLEX\s*\+\s*GLSL_AOSP_SHADER_UTIL_LIB'
            r'\s*\+\s*GLSL_AOSP_SDF_SHADER_LIB\s*\+\s*"""([\s\S]*?)"""', source)
        assert composite is not None
        libraries = ''.join(shader_literal(source, 'const val ' + name) for name in (
            'GLSL_COMPOSITE_SIMPLEX', 'GLSL_AOSP_SHADER_UTIL_LIB', 'GLSL_AOSP_SDF_SHADER_LIB'))
        (folder / 'composite.vert').write_text(vertex)
        (folder / 'composite.frag').write_text(composite[1] + libraries + composite[2])
        subprocess.run(['glslangValidator', '-l', str(folder / 'composite.vert'), str(folder / 'composite.frag')], check=True)
        executable = folder / 'render-test'
        subprocess.run(['cc', str(Path(__file__).with_name('sparkle_swipe_render_test.c')),
                        '-o', str(executable), '-lEGL', '-lGLESv2', '-lm'], check=True)
        env = dict(os.environ, EGL_PLATFORM='surfaceless')
        subprocess.run([str(executable), directory], env=env, check=True)


if __name__ == '__main__':
    main()
