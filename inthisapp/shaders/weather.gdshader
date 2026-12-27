shader_type spatial;
render_mode unshaded, cull_disabled, shadows_disabled;
// the whole weather is a function of "now", so preview and export always look the same
uniform float now = 0.0;
uniform vec4 tint : source_color = vec4(1.0);
uniform vec3 fall = vec3(0.4, -9.0, 0.0);
uniform float sway = 0.0;
uniform float blink = 0.0;
uniform vec3 room = vec3(12.0, 9.0, 12.0);
varying float seed;

void vertex() {
	seed = INSTANCE_CUSTOM.w;
	vec3 p = INSTANCE_CUSTOM.xyz * room + fall * now * (0.7 + 0.6 * seed);
	p.x += sin(now * (0.7 + seed) + seed * 40.0) * sway;
	p.z += cos(now * (0.5 + seed) + seed * 70.0) * sway;
	p.y += sin(now * 0.9 + seed * 20.0) * sway * 0.4;
	p = mod(p, room) - vec3(room.x * 0.5, 0.0, room.z * 0.62);
	float turn = now * (1.0 + 2.0 * seed) * step(0.01, sway) * (1.0 - blink);
	vec3 v = VERTEX;
	v.xy = mat2(vec2(cos(turn), sin(turn)), vec2(-sin(turn), cos(turn))) * v.xy;
	v.x *= mix(1.0, abs(cos(turn * 0.7)) + 0.15, step(0.01, sway) * (1.0 - blink));
	VERTEX = v + p;
}

void fragment() {
	float glow = mix(1.0, 0.5 + 0.5 * sin(now * (2.0 + 3.0 * seed) + seed * 60.0), blink);
	ALBEDO = tint.rgb * (0.8 + 0.4 * seed);
	ALPHA = tint.a * glow;
}
