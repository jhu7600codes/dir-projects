-- robliz: lives next to other apps in the same project, so every object is prefixed robliz_.
-- tables have rls on and no policies: the app can only call the functions at the bottom.
create table public.robliz_players(
  id bigint generated always as identity primary key,
  name text not null check (name ~ '^[A-Za-z0-9_]{3,20}$'),
  pass text, guest boolean not null default false, banned boolean not null default false,
  bux int not null default 150 check (bux >= 0),
  about text not null default '', dm text not null default 'friends' check (dm in ('friends','everyone','nobody')),
  outfit jsonb not null default '{"hair":"","shirt":"shirt_blue","pants":"pants_green","body":"body_blocky","skin":"#f2c14a"}',
  kos int not null default 0, visits int not null default 0, last_bonus date,
  created timestamptz not null default now(), seen timestamptz not null default now(),
  server uuid, joined timestamptz);
create unique index robliz_players_name on public.robliz_players(lower(name));
create index robliz_players_server on public.robliz_players(server) where server is not null;
create table public.robliz_sessions(hash bytea primary key, player bigint not null references public.robliz_players on delete cascade, created timestamptz not null default now(), seen timestamptz not null default now());
create index robliz_sessions_player on public.robliz_sessions(player);
create table public.robliz_tries(key text not null, at timestamptz not null default now());
create index robliz_tries_key on public.robliz_tries(key, at);
create table public.robliz_items(id text primary key, kind text not null check (kind in ('hair','shirt','pants','body','tool')), name text not null, price int not null check (price >= 0), color text not null default '#ffffff', about text not null default '', sort int not null default 0);
create table public.robliz_owned(player bigint not null references public.robliz_players on delete cascade, item text not null references public.robliz_items on delete cascade, primary key(player,item));
create index robliz_owned_item on public.robliz_owned(item);
create table public.robliz_log(id bigint generated always as identity primary key, player bigint not null references public.robliz_players on delete cascade, amount int not null, why text not null, at timestamptz not null default now());
create index robliz_log_player on public.robliz_log(player, at desc);
create table public.robliz_friends(a bigint not null references public.robliz_players on delete cascade, b bigint not null references public.robliz_players on delete cascade, ok boolean not null default false, at timestamptz not null default now(), primary key(a,b), check (a<>b));
create index robliz_friends_b on public.robliz_friends(b);
create table public.robliz_blocks(a bigint not null references public.robliz_players on delete cascade, b bigint not null references public.robliz_players on delete cascade, primary key(a,b));
create index robliz_blocks_b on public.robliz_blocks(b);
create table public.robliz_messages(id bigint generated always as identity primary key, a bigint not null references public.robliz_players on delete cascade, b bigint not null references public.robliz_players on delete cascade, body text not null check (length(body) between 1 and 300), at timestamptz not null default now(), read boolean not null default false);
create index robliz_messages_ab on public.robliz_messages(a,b,id desc);
create index robliz_messages_ba on public.robliz_messages(b,a,id desc);
create table public.robliz_places(id text primary key, name text not null, about text not null, visits int not null default 0, sort int not null default 0);
create table public.robliz_votes(player bigint not null references public.robliz_players on delete cascade, place text not null references public.robliz_places on delete cascade, up boolean not null, primary key(player,place));
create index robliz_votes_place on public.robliz_votes(place);
create table public.robliz_servers(id uuid primary key default gen_random_uuid(), place text not null references public.robliz_places on delete cascade, channel text not null default encode(extensions.gen_random_bytes(18),'hex'), created timestamptz not null default now());
create index robliz_servers_place on public.robliz_servers(place);
create table public.robliz_reports(id bigint generated always as identity primary key, player bigint references public.robliz_players on delete set null, target text not null default '', place text not null default '', kind text not null, body text not null default '', at timestamptz not null default now());
create index robliz_reports_player on public.robliz_reports(player);
do $$ declare t text; begin
  for t in select tablename from pg_tables where schemaname='public' and tablename like 'robliz\_%' loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
  end loop; end $$;

insert into public.robliz_places(id,name,about,sort) values
 ('battle','Brick Battle','Slingshots, swords and two towers. First to 10 KOs wins the round.',1),
 ('obby','Rainbow Obby','Jump your way up the rainbow. Checkpoints save your stage.',2),
 ('town','Stud Town','Hang out, dance, and show off your fit.',3);
insert into public.robliz_items(id,kind,name,price,color,about,sort) values
 ('body_smooth','body','Smooth Body',350,'','Round arms, round legs, same square head. Works with all hair and shirts.',1),
 ('body_blocky','body','Blocky Body',0,'','The classic.',2),
 ('hair_black','hair','Spiky Black Hair',95,'#1c1c22','Makes the whole avatar.',3),
 ('hair_ginger','hair','Spiky Ginger Hair',95,'#c9822b','On fire, but in a good way.',4),
 ('hair_white','hair','Spiky White Hair',120,'#e8e8ef','Main character energy.',5),
 ('hair_purple','hair','Spiky Purple Hair',150,'#7a35d0','Robliz purple.',6),
 ('shirt_blue','shirt','Blue Shirt',0,'#7fa9d6','Goes with everything.',7),
 ('shirt_black','shirt','Black Shirt',0,'#23252b','Free and stylish.',8),
 ('shirt_red','shirt','Red Shirt',15,'#d8453b','For the red tower.',9),
 ('shirt_purple','shirt','Purple Shirt',15,'#8a55cc','Matches the app.',10),
 ('shirt_orange','shirt','Orange Shirt',15,'#e8833a','Very visible.',11),
 ('shirt_white','shirt','White Shirt',20,'#eceef1','Do not spill anything.',12),
 ('pants_green','pants','Green Pants',0,'#4f9a3e','The noob look.',13),
 ('pants_dark','pants','Dark Jeans',0,'#2b3040','Safe choice.',14),
 ('pants_red','pants','Red Pants',15,'#a8322a','Bold.',15),
 ('pants_sand','pants','Sand Pants',15,'#c8b48a','Beach day.',16),
 ('tool_balloon','tool','Balloon',60,'#d8453b','Hold it to fall slowly. Works in Stud Town.',17),
 ('tool_spring','tool','Spring',80,'#e0b23a','Hold it to jump higher. Works in Stud Town.',18);

create function public.robliz_tries_hit(k text, n int, span interval) returns void language plpgsql security definer set search_path='' as $$ begin
  delete from public.robliz_tries where at < now()-interval '1 day';
  if (select count(*) from public.robliz_tries where key=k and at>now()-span) >= n then raise exception 'Too many tries. Wait a bit.'; end if;
  insert into public.robliz_tries(key) values (k); end $$;
create function public.robliz_ip() returns text language sql stable set search_path='' as $$
  select encode(extensions.digest(coalesce(split_part(current_setting('request.headers',true)::json->>'x-forwarded-for',',',1),'?'),'sha256'),'hex') $$;
create function public.robliz_auth(t text) returns public.robliz_players language plpgsql security definer set search_path='' as $$ declare p public.robliz_players; begin
  select x.* into p from public.robliz_sessions s join public.robliz_players x on x.id=s.player where s.hash=extensions.digest(t,'sha256') and s.seen>now()-interval '90 days';
  if p.id is null then raise exception 'Please log in again.'; end if;
  if p.banned then raise exception 'This account is banned.'; end if;
  update public.robliz_players set seen=now() where id=p.id and seen<now()-interval '10 seconds';
  update public.robliz_sessions set seen=now() where hash=extensions.digest(t,'sha256') and seen<now()-interval '1 hour';
  return p; end $$;
create function public.robliz_member(t text) returns public.robliz_players language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(t); begin
  if p.guest then raise exception 'Guests can only play. Sign up to do that.'; end if; return p; end $$;
create function public.robliz_open(pid bigint) returns text language plpgsql security definer set search_path='' as $$ declare t text := encode(extensions.gen_random_bytes(32),'hex'); begin
  insert into public.robliz_sessions(hash,player) values (extensions.digest(t,'sha256'),pid); return t; end $$;
create function public.robliz_pass_ok(p text) returns void language plpgsql set search_path='' as $$ begin
  if p is null or length(p)<8 then raise exception 'Password needs 8 or more characters.'; end if;
  if octet_length(p)>72 then raise exception 'That password is too long.'; end if; end $$;
create function public.robliz_card(p public.robliz_players) returns jsonb language sql stable security definer set search_path='' as $$
  select jsonb_build_object('name',p.name,'outfit',p.outfit,'online',p.seen>now()-interval '60 seconds',
   'place',case when p.server is not null and p.seen>now()-interval '60 seconds' then (select s.place from public.robliz_servers s where s.id=p.server) end) $$;
create function public.robliz_are_friends(x bigint,y bigint) returns boolean language sql stable security definer set search_path='' as $$
  select exists(select 1 from public.robliz_friends where ok and ((a=x and b=y) or (a=y and b=x))) $$;
create function public.robliz_blocked(x bigint,y bigint) returns boolean language sql stable security definer set search_path='' as $$
  select exists(select 1 from public.robliz_blocks where (a=x and b=y) or (a=y and b=x)) $$;
create function public.robliz_find(n text) returns public.robliz_players language plpgsql stable security definer set search_path='' as $$ declare p public.robliz_players; begin
  select * into p from public.robliz_players where lower(name)=lower(n) and not guest; if p.id is null then raise exception 'No player called that.'; end if; return p; end $$;
create function public.robliz_pay(pid bigint, n int, w text) returns void language sql security definer set search_path='' as $$
  update public.robliz_players set bux=bux+n where id=pid; insert into public.robliz_log(player,amount,why) values (pid,n,w); $$;

-- functions the app calls ---------------------------------------------------
create function public.robliz_signup(p_name text,p_pass text) returns jsonb language plpgsql security definer set search_path='' as $$ declare pid bigint; begin
  if p_name is null or p_name !~ '^[A-Za-z0-9_]{3,16}$' then raise exception 'Names are 3 to 16 letters, numbers or _.'; end if;
  if p_name ~* '^(robliz|admin|moderator|system|guest)' then raise exception 'That name is taken.'; end if;
  perform public.robliz_pass_ok(p_pass);
  if exists(select 1 from public.robliz_players where lower(name)=lower(p_name)) then raise exception 'That name is taken.'; end if;
  perform public.robliz_tries_hit('new:'||public.robliz_ip(),6,interval '1 day');
  begin insert into public.robliz_players(name,pass) values (p_name,extensions.crypt(p_pass,extensions.gen_salt('bf',10))) returning id into pid;
  exception when unique_violation then raise exception 'That name is taken.'; end;
  insert into public.robliz_log(player,amount,why) values (pid,150,'Starter gift');
  return jsonb_build_object('token',public.robliz_open(pid)); end $$;
create function public.robliz_login(p_name text,p_pass text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players; k text := 'in:'||lower(left(coalesce(p_name,''),20)); begin
  -- a wrong password returns instead of raising, so the failed try is kept
  if (select count(*) from public.robliz_tries where key=k and at>now()-interval '10 minutes')>=8 or (select count(*) from public.robliz_tries where key='in:'||public.robliz_ip() and at>now()-interval '10 minutes')>=30 then
    return jsonb_build_object('error','Too many tries. Wait 10 minutes.'); end if;
  select * into p from public.robliz_players where lower(name)=lower(p_name) and not guest;
  if p.id is null or left(coalesce(p_pass,''),200)='' or p.pass is distinct from extensions.crypt(p_pass,p.pass) then
    insert into public.robliz_tries(key) values (k),('in:'||public.robliz_ip()); return jsonb_build_object('error','Wrong name or password.'); end if;
  if p.banned then return jsonb_build_object('error','This account is banned.'); end if;
  delete from public.robliz_tries where key=k; return jsonb_build_object('token',public.robliz_open(p.id)); end $$;
create function public.robliz_guest() returns jsonb language plpgsql security definer set search_path='' as $$ declare pid bigint; begin
  perform public.robliz_tries_hit('guest:'||public.robliz_ip(),15,interval '1 day');
  insert into public.robliz_players(name,guest,bux) values ('Guest_'||upper(substr(encode(extensions.gen_random_bytes(5),'hex'),1,7)),true,0) returning id into pid;
  return jsonb_build_object('token',public.robliz_open(pid)); end $$;
create function public.robliz_logout(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  delete from public.robliz_sessions where hash=extensions.digest(p_token,'sha256'); update public.robliz_players set server=null where id=p.id;
  if p.guest then delete from public.robliz_players where id=p.id; end if; return '{}'; end $$;
create function public.robliz_me(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); got boolean := false; begin
  if not p.guest then
    update public.robliz_players set last_bonus=(now() at time zone 'utc')::date where id=p.id and last_bonus is distinct from (now() at time zone 'utc')::date;
    if found then got := true; perform public.robliz_pay(p.id,25,'Daily bonus'); end if;
    select * into p from public.robliz_players where id=p.id; end if;
  return jsonb_build_object('id',p.id,'name',p.name,'guest',p.guest,'bux',p.bux,'about',p.about,'dm',p.dm,'outfit',p.outfit,'kos',p.kos,'visits',p.visits,'bonus',got,
   'owned',(select coalesce(jsonb_agg(id),'[]') from public.robliz_items i where price=0 or exists(select 1 from public.robliz_owned o where o.player=p.id and o.item=i.id)),
   'unread',(select count(*) from public.robliz_messages where b=p.id and not read),
   'requests',(select count(*) from public.robliz_friends where b=p.id and not ok)); end $$;
create function public.robliz_catalog() returns jsonb language sql stable security definer set search_path='' as $$
  select jsonb_agg(to_jsonb(i) order by sort) from public.robliz_items i $$;
create function public.robliz_buy(p_token text,p_item text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); i public.robliz_items; begin
  select * into i from public.robliz_items where id=p_item; if i.id is null then raise exception 'That item is gone.'; end if;
  select * into p from public.robliz_players where id=p.id for update;
  if i.price=0 or exists(select 1 from public.robliz_owned where player=p.id and item=i.id) then raise exception 'You already own it.'; end if;
  if p.bux<i.price then raise exception 'You need % more blizbux.', i.price-p.bux; end if;
  insert into public.robliz_owned values (p.id,i.id); perform public.robliz_pay(p.id,-i.price,i.name);
  return jsonb_build_object('bux',p.bux-i.price); end $$;
create function public.robliz_wear(p_token text,p_kind text,p_value text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); o jsonb; begin
  if p_kind='skin' then if p_value is null or p_value !~ '^#[0-9a-f]{6}$' then raise exception 'Bad color.'; end if;
  elsif p_kind='hair' and p_value='' then null;
  elsif p_kind not in ('hair','shirt','pants','body') or not exists(select 1 from public.robliz_items i where i.id=p_value and i.kind=p_kind and (i.price=0 or exists(select 1 from public.robliz_owned w where w.player=p.id and w.item=i.id))) then raise exception 'You do not own that.'; end if;
  update public.robliz_players set outfit=outfit||jsonb_build_object(p_kind,p_value) where id=p.id returning outfit into o; return o; end $$;
create function public.robliz_history(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); begin
  return (select coalesce(jsonb_agg(jsonb_build_object('amount',amount,'why',why)),'[]') from (select amount,why from public.robliz_log where player=p.id order by id desc limit 30) x); end $$;
create function public.robliz_profile(p_token text,p_name text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); q public.robliz_players := public.robliz_find(p_name); begin
  return public.robliz_card(q)||jsonb_build_object('about',q.about,'kos',q.kos,'visits',q.visits,
   'friends',(select count(*) from public.robliz_friends where ok and q.id in (a,b)),
   'friend',case when public.robliz_are_friends(p.id,q.id) then 'yes' when exists(select 1 from public.robliz_friends where a=p.id and b=q.id) then 'sent' when exists(select 1 from public.robliz_friends where a=q.id and b=p.id) then 'asked' else 'no' end,
   'blocked',exists(select 1 from public.robliz_blocks where a=p.id and b=q.id)); end $$;
create function public.robliz_friend_list(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  return jsonb_build_object(
   'friends',(select coalesce(jsonb_agg(public.robliz_card(x) order by x.seen desc),'[]') from public.robliz_players x join public.robliz_friends f on f.ok and ((f.a=p.id and f.b=x.id) or (f.b=p.id and f.a=x.id))),
   'requests',(select coalesce(jsonb_agg(public.robliz_card(x)),'[]') from public.robliz_players x join public.robliz_friends f on not f.ok and f.b=p.id and f.a=x.id)); end $$;
create function public.robliz_friend(p_token text,p_name text,p_do text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); q public.robliz_players := public.robliz_find(p_name); begin
  if p.id=q.id then raise exception 'That is you.'; end if;
  if p_do='add' then
    if public.robliz_blocked(p.id,q.id) then raise exception 'You can not add this player.'; end if;
    update public.robliz_friends set ok=true where a=q.id and b=p.id;
    if not found then perform public.robliz_tries_hit('fr:'||p.id,30,interval '1 hour'); insert into public.robliz_friends(a,b) values (p.id,q.id) on conflict do nothing; end if;
  elsif p_do='remove' then delete from public.robliz_friends where (a=p.id and b=q.id) or (a=q.id and b=p.id);
  elsif p_do='block' then delete from public.robliz_friends where (a=p.id and b=q.id) or (a=q.id and b=p.id); insert into public.robliz_blocks values (p.id,q.id) on conflict do nothing;
  elsif p_do='unblock' then delete from public.robliz_blocks where a=p.id and b=q.id;
  else raise exception 'Unknown action.'; end if; return '{}'; end $$;
create function public.robliz_block_list(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  return (select coalesce(jsonb_agg(public.robliz_card(x)),'[]') from public.robliz_players x join public.robliz_blocks b on b.a=p.id and b.b=x.id); end $$;
create function public.robliz_search(p_token text,p_text text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); q text := regexp_replace(lower(coalesce(p_text,'')),'[^a-z0-9_]','','g'); begin
  if length(q)<2 then return '[]'; end if;
  return (select coalesce(jsonb_agg(public.robliz_card(x)),'[]') from public.robliz_players x where x.id in (select z.id from public.robliz_players z where not z.guest and not z.banned and z.id<>p.id and starts_with(lower(z.name),q) order by length(z.name) limit 20)); end $$;
create function public.robliz_send(p_token text,p_name text,p_body text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); q public.robliz_players := public.robliz_find(p_name); b text := trim(coalesce(p_body,'')); begin
  if b='' or length(b)>300 then raise exception 'Messages are 1 to 300 characters.'; end if;
  if p.id=q.id or public.robliz_blocked(p.id,q.id) or q.dm='nobody' or (q.dm='friends' and not public.robliz_are_friends(p.id,q.id)) then raise exception 'You can not message this player.'; end if;
  perform public.robliz_tries_hit('dm:'||p.id,20,interval '1 minute');
  insert into public.robliz_messages(a,b,body) values (p.id,q.id,b); return '{}'; end $$;
create function public.robliz_chats(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  return (select coalesce(jsonb_agg(public.robliz_card(x)||jsonb_build_object('body',m.body,'mine',m.a=p.id,'at',m.at,'unread',m.b=p.id and not m.read) order by m.id desc),'[]') from
   (select distinct on (case when a=p.id then b else a end) *, case when a=p.id then b else a end o from public.robliz_messages where p.id in (a,b) order by case when a=p.id then b else a end, id desc) m join public.robliz_players x on x.id=m.o); end $$;
create function public.robliz_chat(p_token text,p_name text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); q public.robliz_players := public.robliz_find(p_name); begin
  update public.robliz_messages set read=true where b=p.id and a=q.id and not read;
  return (select coalesce(jsonb_agg(jsonb_build_object('body',body,'mine',a=p.id) order by id),'[]') from (select * from public.robliz_messages where (a=p.id and b=q.id) or (a=q.id and b=p.id) order by id desc limit 60) z); end $$;
create function public.robliz_place_list(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  return (select jsonb_agg(jsonb_build_object('id',l.id,'name',l.name,'about',l.about,'visits',l.visits,
   'playing',(select count(*) from public.robliz_servers s join public.robliz_players x on x.server=s.id where s.place=l.id and x.seen>now()-interval '60 seconds'),
   'up',(select count(*) from public.robliz_votes v where v.place=l.id and v.up),'down',(select count(*) from public.robliz_votes v where v.place=l.id and not v.up),
   'mine',(select v.up from public.robliz_votes v where v.place=l.id and v.player=p.id),
   'servers',(select coalesce(jsonb_agg(z),'[]') from (select s.id, jsonb_agg(x.name) players from public.robliz_servers s join public.robliz_players x on x.server=s.id and x.seen>now()-interval '60 seconds' where s.place=l.id group by s.id limit 20) z)) order by l.sort) from public.robliz_places l); end $$;
create function public.robliz_vote(p_token text,p_place text,p_up boolean) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); begin
  insert into public.robliz_votes values (p.id,p_place,p_up) on conflict (player,place) do update set up=excluded.up; return '{}'; end $$;
-- p_server: a server id, or null for any. p_friend: join the server this friend is in
create function public.robliz_join(p_token text,p_place text,p_server uuid default null,p_friend text default null) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); s public.robliz_servers; q public.robliz_players; begin
  perform public.robliz_tries_hit('join:'||p.id,30,interval '5 minutes');
  update public.robliz_players set server=null where id=p.id;
  perform pg_advisory_xact_lock(hashtext('robliz_join'));
  delete from public.robliz_servers z where created<now()-interval '2 minutes' and not exists(select 1 from public.robliz_players x where x.server=z.id and x.seen>now()-interval '2 minutes');
  if p_friend is not null then q := public.robliz_find(p_friend); if not public.robliz_are_friends(p.id,q.id) then raise exception 'You are not friends.'; end if; p_server := q.server; if p_server is null then raise exception 'They already left.'; end if; end if;
  select z.* into s from public.robliz_servers z where (p_server is null or z.id=p_server) and (p_friend is not null or z.place=p_place)
   and (select count(*) from public.robliz_players x where x.server=z.id and x.seen>now()-interval '60 seconds')<12
   order by (select count(*) from public.robliz_players x where x.server=z.id and x.seen>now()-interval '60 seconds') desc limit 1;
  if s.id is null then if p_server is not null then raise exception 'That server is full or closed.'; end if;
    insert into public.robliz_servers(place) values (p_place) returning * into s; end if;
  update public.robliz_players set server=s.id,joined=now(),seen=now(),visits=visits+1 where id=p.id; update public.robliz_places set visits=visits+1 where id=s.place;
  return jsonb_build_object('server',s.id,'place',s.place,'channel',s.channel,'epoch',extract(epoch from s.created),'now',extract(epoch from now())); end $$;
-- called every 30 seconds in game: keeps the seat and returns who is really here
create function public.robliz_beat(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  update public.robliz_players set seen=now() where id=p.id;
  return (select coalesce(jsonb_agg(jsonb_build_object('id',x.id,'name',x.name,'outfit',x.outfit)),'[]') from public.robliz_players x where x.server=p.server and x.seen>now()-interval '60 seconds'); end $$;
create function public.robliz_leave(p_token text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin update public.robliz_players set server=null where id=p.id; return '{}'; end $$;
-- the game itself runs on phones, so rewards are limited by time and by day instead of trusted
create function public.robliz_reward(p_token text,p_what text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); pl text; day timestamptz := date_trunc('day',now() at time zone 'utc') at time zone 'utc'; n int; begin
  if p.guest then return jsonb_build_object('got',0); end if;
  select * into p from public.robliz_players where id=p.id for update; select place into pl from public.robliz_servers where id=p.server;
  if p_what='ko' and pl='battle' then
    if (select count(*) from public.robliz_tries where key='ko:'||p.id and at>now()-interval '1 minute')<15 then insert into public.robliz_tries(key) values ('ko:'||p.id); update public.robliz_players set kos=kos+1 where id=p.id; end if; return jsonb_build_object('got',0);
  elsif p_what='win' and pl='battle' and p.joined<now()-interval '45 seconds' then
    select count(*) into n from public.robliz_log where player=p.id and why='Won a round' and at>=day;
    if n<10 and not exists(select 1 from public.robliz_log where player=p.id and why='Won a round' and at>now()-interval '90 seconds') then perform public.robliz_pay(p.id,10,'Won a round'); return jsonb_build_object('got',10); end if;
  elsif p_what='obby' and pl='obby' and p.joined<now()-interval '45 seconds' then
    if not exists(select 1 from public.robliz_log where player=p.id and why='Finished the obby' and at>=day) then perform public.robliz_pay(p.id,15,'Finished the obby'); return jsonb_build_object('got',15); end if;
  end if; return jsonb_build_object('got',0); end $$;
create function public.robliz_report(p_token text,p_target text,p_kind text,p_body text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_auth(p_token); begin
  perform public.robliz_tries_hit('rep:'||p.id,10,interval '1 hour');
  insert into public.robliz_reports(player,target,place,kind,body) values (p.id,left(coalesce(p_target,''),20),coalesce((select place from public.robliz_servers where id=p.server),''),left(coalesce(p_kind,'?'),40),left(coalesce(p_body,''),300)); return '{}'; end $$;
create function public.robliz_settings(p_token text,p_about text,p_dm text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); begin
  update public.robliz_players set about=left(coalesce(p_about,about),200),dm=coalesce(p_dm,dm) where id=p.id; return '{}'; end $$;
create function public.robliz_password(p_token text,p_old text,p_new text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); begin
  perform public.robliz_pass_ok(p_new); if (select count(*) from public.robliz_tries where key='pw:'||p.id and at>now()-interval '10 minutes')>=8 then return jsonb_build_object('error','Too many tries. Wait 10 minutes.'); end if;
  if p.pass is distinct from extensions.crypt(coalesce(p_old,''),p.pass) then insert into public.robliz_tries(key) values ('pw:'||p.id); return jsonb_build_object('error','The old password is wrong.'); end if;
  update public.robliz_players set pass=extensions.crypt(p_new,extensions.gen_salt('bf',10)) where id=p.id;
  delete from public.robliz_sessions where player=p.id and hash<>extensions.digest(p_token,'sha256'); return '{}'; end $$;
create function public.robliz_delete(p_token text,p_pass text) returns jsonb language plpgsql security definer set search_path='' as $$ declare p public.robliz_players := public.robliz_member(p_token); begin
  if (select count(*) from public.robliz_tries where key='pw:'||p.id and at>now()-interval '10 minutes')>=8 then return jsonb_build_object('error','Too many tries. Wait 10 minutes.'); end if;
  if p.pass is distinct from extensions.crypt(coalesce(p_pass,''),p.pass) then insert into public.robliz_tries(key) values ('pw:'||p.id); return jsonb_build_object('error','Wrong password.'); end if;
  delete from public.robliz_players where id=p.id; return '{}'; end $$;

do $$ declare f record; begin
  for f in select oid::regprocedure::text s, proname from pg_proc where pronamespace='public'::regnamespace and proname like 'robliz\_%' loop
    execute 'revoke all on function '||f.s||' from public, anon, authenticated';
    if f.proname not in ('robliz_tries_hit','robliz_ip','robliz_auth','robliz_member','robliz_open','robliz_pass_ok','robliz_card','robliz_are_friends','robliz_blocked','robliz_find','robliz_pay') then
      execute 'grant execute on function '||f.s||' to anon'; end if;
  end loop; end $$;
select cron.schedule('robliz-cleanup','41 3 * * *',$$delete from public.robliz_players where guest and seen<now()-interval '1 day'; delete from public.robliz_sessions where seen<now()-interval '90 days'; delete from public.robliz_tries where at<now()-interval '1 day'; delete from public.robliz_messages where at<now()-interval '90 days';$$);
notify pgrst,'reload schema';
