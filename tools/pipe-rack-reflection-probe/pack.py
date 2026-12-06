import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path('src/main/resources')
core = 'assets/icheme/shaders/core/equipment_reflection'
source = (root / (core + '.fsh')).read_text(encoding='utf-8')
description = json.loads((root / (core + '.json')).read_text(encoding='utf-8'))
assert description['samplers'] == []
description['samplers'] = [{'name': 'RackProbe'}]
description['uniforms'].extend([
    {'name': 'ProbeCenter', 'type': 'float', 'count': 4, 'values': [0.0, 0.0, 0.0, 0.0]},
    {'name': 'ProbeAmount', 'type': 'float', 'count': 1, 'values': [0.0]},
])
source = source.replace('uniform float Strength;', '''uniform float Strength;
uniform sampler2D RackProbe;
// Capture position relative to the camera, and inverse squared radius.
uniform vec4 ProbeCenter;
uniform float ProbeAmount;''')
source = source.replace('void main() {', '''vec3 rackProbe(vec3 direction, float blur) {
    vec2 uv = direction.xz / dot(abs(direction), vec3(1.0));
    if (direction.y < 0.0) {
        vec2 signNotZero = mix(vec2(-1.0), vec2(1.0), greaterThanEqual(uv, vec2(0.0)));
        uv = (1.0 - abs(uv.yx)) * signNotZero;
    }
    uv = uv * 0.5 + 0.5;
    float tile = step(0.47, blur) + step(0.70, blur);
    vec2 atlas = (uv * 127.0 + vec2(128.0 * tile + 0.5, 0.5)) / vec2(384.0, 128.0);
    vec3 local = texture(RackProbe, atlas).rgb;
    return mix(vec3(dot(local, vec3(0.2126, 0.7152, 0.0722))), local, 0.30);
}

void main() {''')
base = '    fragColor = vec4(vec3(surround * reflected + direct), reflected + direct);'
assert source.count(base) == 1
source = source.replace(base, '''    vec3 environment = vec3(surround);
    if (ProbeAmount > 0.0) {
        vec3 fromProbe = position - ProbeCenter.xyz;
        float rangeSq = dot(fromProbe, fromProbe) * ProbeCenter.w;
        if (rangeSq < 1.0) {
            float influence = ProbeAmount * (1.0 - smoothstep(0.23, 1.0, rangeSq));
            environment = mix(environment, rackProbe(r, blur), influence);
        }
    }
    fragColor = vec4(environment * reflected + vec3(direct), reflected + direct);''')
dest = Path('run/mcp-client/resourcepacks/rack-reflection-probe.zip')
with ZipFile(dest, 'x', ZIP_DEFLATED) as pack:
    pack.writestr('pack.mcmeta', json.dumps({'pack': {'pack_format': 34, 'description': 'One cached pipe-rack reflection probe'}}))
    pack.writestr(core + '.json', json.dumps(description))
    pack.writestr(core + '.fsh', source)
