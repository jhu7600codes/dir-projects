shader_type spatial;
render_mode diffuse_lambert_wrap, specular_disabled;
// turns the hue of a costume, so a few models can play a whole town
uniform sampler2D skin : source_color, filter_linear_mipmap;
uniform float hue = 0.0;
uniform float sat = 1.0;
uniform float val = 1.0;
// for heads: paints the brown parts, which is only the hair. skin is much lighter
uniform vec3 hair : source_color = vec3(0.3, 0.1, 0.05);
uniform float dyed = 0.0;
// blond hair is nearly as light as skin, but it has its own column in the texture: from, to
uniform vec2 hair_column = vec2(-1.0);

void fragment() {
	vec3 c = texture(skin, UV).rgb;
	float is_hair = dyed * step(0.06, c.r - c.b) * (1.0 - smoothstep(0.6, 0.68, c.r));
	if (hair_column.x >= 0.0) {
		is_hair = dyed * step(hair_column.x, UV.x) * step(UV.x, hair_column.y);
	}
	c = mix(c, hair * (0.35 + c.r * 1.3), is_hair);
	float a = hue * 6.2831853;
	vec3 k = vec3(0.57735);
	c = c * cos(a) + cross(k, c) * sin(a) + k * dot(k, c) * (1.0 - cos(a));
	float grey = dot(c, vec3(0.3, 0.59, 0.11));
	ALBEDO = clamp(mix(vec3(grey), c, sat) * val, 0.0, 1.0);
	ROUGHNESS = 1.0;
}
