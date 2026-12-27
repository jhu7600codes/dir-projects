shader_type canvas_item;
// amount 0: nothing, 1: the page is covered in ink
uniform sampler2D noise : repeat_enable, filter_linear;
uniform float amount = 0.0;
uniform vec4 ink : source_color = vec4(0.13, 0.09, 0.08, 1.0);

void fragment() {
	vec2 p = UV - 0.5;
	p.y *= 1.78;
	float n = texture(noise, UV * vec2(1.0, 1.78) * 1.4).r;
	float edge = n * 0.62 + (1.05 - length(p)) * 0.42;
	float a = smoothstep(edge - 0.02, edge + 0.015, amount * 1.12);
	COLOR = vec4(ink.rgb, a);
}
