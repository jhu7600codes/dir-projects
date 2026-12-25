-- a color for every body part, and shirt/pants can be taken off.
-- the app always draws a t-shirt and shorts over bare parts that look like skin (see Avatar.outfit_of).
alter table public.robliz_players alter column outfit set default '{"hair":"","shirt":"shirt_blue","pants":"pants_green","body":"body_blocky","head":"#f2c14a","torso":"#3f86dc","arm_l":"#f2c14a","arm_r":"#f2c14a","leg_l":"#4f9a3e","leg_r":"#4f9a3e"}';
update public.robliz_players set outfit = (outfit - 'skin') || jsonb_build_object('head',outfit->>'skin','torso',outfit->>'skin','arm_l',outfit->>'skin','arm_r',outfit->>'skin','leg_l',outfit->>'skin','leg_r',outfit->>'skin') where outfit ? 'skin';
create or replace function public.robliz_wear(p_token text,p_kind text,p_value text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); o jsonb; begin
  if p_value is null then raise exception 'Pick something.'; end if;
  if p_kind in ('all','head','torso','arm_l','arm_r','leg_l','leg_r') then
    if p_value not in ('#f3e3d3','#f2c14a','#d89a66','#8d5a38','#5b3a26','#e8a0a0','#e0463c','#f08a2c','#3f86dc','#7fa9d6','#4f9a3e','#6db35c','#a06bff','#5e19b0','#c9ccd4','#eceef1','#6b7076','#2b2d36') then raise exception 'Bad color.'; end if;
    o := case when p_kind='all' then jsonb_build_object('head',p_value,'torso',p_value,'arm_l',p_value,'arm_r',p_value,'leg_l',p_value,'leg_r',p_value) else jsonb_build_object(p_kind,p_value) end;
  elsif p_kind in ('hair','shirt','pants') and p_value='' then o := jsonb_build_object(p_kind,'');
  elsif p_kind in ('hair','shirt','pants','body') and exists(select 1 from public.robliz_items i where i.id=p_value and i.kind=p_kind and (i.price=0 or exists(select 1 from public.robliz_owned w where w.player=p.id and w.item=i.id))) then o := jsonb_build_object(p_kind,p_value);
  else raise exception 'You do not own that.'; end if;
  update public.robliz_players set outfit=outfit||o where id=p.id returning outfit into o; return o; end $$;
revoke all on function public.robliz_wear(text,text,text) from public, authenticated;
grant execute on function public.robliz_wear(text,text,text) to anon;
