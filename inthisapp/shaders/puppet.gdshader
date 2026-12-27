shader_type spatial;
render_mode diffuse_lambert_wrap, specular_disabled;
// turns the hue of a costume, so a few models can play a whole town
uniform sampler2D skin : source_color, filter_linear_mipmap;
uniform float hue = 0.0;
uniform float sat = 1.0;
uniform float val = 1.0;

void fragment() {
	vec3 c = texture(skin, UV).rgb;
	float a = hue * 6.2831853;
	vec3 k = vec3(0.57735);
	c = c * cos(a) + cross(k, c) * sin(a) + k * dot(k, c) * (1.0 - cos(a));
	float grey = dot(c, vec3(0.3, 0.59, 0.11));
	ALBEDO = clamp(mix(vec3(grey), c, sat) * val, 0.0, 1.0);
	ROUGHNESS = 1.0;
}
