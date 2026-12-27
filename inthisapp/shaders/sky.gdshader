shader_type spatial;
render_mode unshaded, cull_front, fog_disabled, shadows_disabled, depth_draw_never;
uniform vec3 top : source_color;
uniform vec3 low : source_color;
uniform vec3 disc : source_color;
uniform float stars = 0.0;
uniform vec3 disc_at = vec3(0.25, 0.42, -1.0);
varying vec3 dir;

void vertex() { dir = VERTEX; }

void fragment() {
	vec3 d = normalize(dir);
	vec3 c = mix(low, top, smoothstep(0.0, 0.55, d.y));
	vec2 g = d.xy / max(0.2, -d.z) * 26.0;
	vec2 id = floor(g);
	vec2 h = fract(sin(vec2(dot(id, vec2(127.1, 311.7)), dot(id, vec2(269.5, 183.3)))) * 43758.5453);
	float s = smoothstep(0.10, 0.03, length(fract(g) - 0.2 - 0.6 * h)) * step(0.72, h.x);
	c += s * stars * smoothstep(0.05, 0.3, d.y);
	float r = distance(d, normalize(disc_at));
	c = mix(c, disc, smoothstep(0.115, 0.108, r));
	c += disc * 0.16 * smoothstep(0.42, 0.1, r);
	ALBEDO = c;
}
