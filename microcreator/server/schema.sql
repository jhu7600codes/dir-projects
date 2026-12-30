-- MicroCreator online: accounts, published nations, citizenship.
-- lives next to other apps in a shared database, so everything is prefixed mc_ and this file only ever creates.
-- tables are locked (rls on, no policies, no grants). the app only talks to the mc_ functions below.

create table public.mc_users (
  id bigint generated always as identity primary key, name text not null, pass text not null,
  banned boolean not null default false, created timestamptz not null default now());
create unique index mc_users_name on public.mc_users (lower(name));

create table public.mc_sessions (
  token text primary key, usr bigint not null references public.mc_users on delete cascade, expires timestamptz not null default now() + interval '90 days');
create index mc_sessions_usr on public.mc_sessions (usr);

create table public.mc_nations (
  id bigint generated always as identity primary key, code text not null unique, owner bigint not null references public.mc_users on delete cascade,
  name text not null, motto text not null default '', data jsonb not null, thumb jsonb not null,
  listed boolean not null default false, open boolean not null default true, hidden boolean not null default false,
  next_no int not null default 1, created timestamptz not null default now(), updated timestamptz not null default now());
create index mc_nations_owner on public.mc_nations (owner);
create index mc_nations_new on public.mc_nations (id desc) where listed and not hidden;

create table public.mc_members (
  id bigint generated always as identity primary key, nation bigint not null references public.mc_nations on delete cascade,
  usr bigint references public.mc_users on delete cascade, receipt text unique, name text not null, why text not null default '',
  role text not null default 'citizen', no int, status text not null default 'pending' check (status in ('pending', 'citizen', 'rejected')),
  created timestamptz not null default now(), decided timestamptz);
create unique index mc_members_once on public.mc_members (nation, usr) where usr is not null;
create index mc_members_nation on public.mc_members (nation, status);
create index mc_members_usr on public.mc_members (usr);

create table public.mc_reports (
  id bigint generated always as identity primary key, nation bigint not null references public.mc_nations on delete cascade,
  usr bigint references public.mc_users on delete set null, why text not null, at timestamptz not null default now());
create index mc_reports_nation on public.mc_reports (nation);
create index mc_reports_usr on public.mc_reports (usr);

create table public.mc_tries (id bigint generated always as identity primary key, key text not null, at timestamptz not null default now());
create index mc_tries_key on public.mc_tries (key, at);

alter table public.mc_users enable row level security;
alter table public.mc_sessions enable row level security;
alter table public.mc_nations enable row level security;
alter table public.mc_members enable row level security;
alter table public.mc_reports enable row level security;
alter table public.mc_tries enable row level security;
revoke all on public.mc_users, public.mc_sessions, public.mc_nations, public.mc_members, public.mc_reports, public.mc_tries from anon, authenticated;

-- ---------- internal helpers (not callable from outside, see the revokes at the end) ----------
create function public.mc_sha(p text) returns text language sql immutable set search_path to '' as $$ select encode(extensions.digest(p, 'sha256'), 'hex') $$;

-- who is calling, as a hash: enough to count tries, not a stored address
create function public.mc_ip() returns text language sql stable set search_path to '' as $$
  select left(public.mc_sha('mc:' || coalesce(h->>'cf-connecting-ip', split_part(h->>'x-forwarded-for', ',', 1), 'none')), 24)
  from (select coalesce(nullif(current_setting('request.headers', true), ''), '{}')::jsonb h) q $$;

create function public.mc_hit(p_key text, p_max int, p_for interval) returns void language plpgsql security definer set search_path to '' as $$ begin
  delete from public.mc_tries where at < now() - interval '2 days';
  if (select count(*) from public.mc_tries where key = p_key and at > now() - p_for) >= p_max then raise exception 'too many tries, wait a bit'; end if;
  insert into public.mc_tries (key) values (p_key); end $$;

create function public.mc_auth(p_token text) returns bigint language plpgsql stable security definer set search_path to '' as $$ declare u bigint; begin
  select s.usr into u from public.mc_sessions s join public.mc_users x on x.id = s.usr
    where s.token = public.mc_sha(coalesce(p_token, '')) and s.expires > now() and not x.banned;
  if u is null then raise exception 'log in again'; end if; return u; end $$;

create function public.mc_open(p_usr bigint) returns jsonb language plpgsql security definer set search_path to '' as $$ declare t text := encode(extensions.gen_random_bytes(32), 'hex'); begin
  delete from public.mc_sessions where usr = p_usr and expires < now();
  insert into public.mc_sessions (token, usr) values (public.mc_sha(t), p_usr);
  return jsonb_build_object('token', t, 'name', (select name from public.mc_users where id = p_usr)); end $$;

create function public.mc_pass_ok(p text) returns void language plpgsql immutable set search_path to '' as $$ begin
  if p is null or length(p) < 8 then raise exception 'passwords need at least 8 characters'; end if;
  if octet_length(p) > 72 then raise exception 'that password is too long'; end if; end $$;

create function public.mc_line(p text, p_max int) returns text language sql immutable set search_path to '' as $$
  select left(btrim(regexp_replace(coalesce(p, ''), '[[:cntrl:]]+', ' ', 'g')), p_max) $$;

create function public.mc_find(p_code text) returns bigint language plpgsql stable security definer set search_path to '' as $$ declare n bigint; begin
  select id into n from public.mc_nations where code = upper(btrim(coalesce(p_code, ''))) and not hidden;
  if n is null then raise exception 'no nation with that code'; end if; return n; end $$;

create function public.mc_mine(p_token text, p_code text) returns bigint language plpgsql stable security definer set search_path to '' as $$ declare n bigint; u bigint := public.mc_auth(p_token); begin
  select id into n from public.mc_nations where code = upper(btrim(coalesce(p_code, ''))) and owner = u;
  if n is null then raise exception 'that nation is not yours'; end if; return n; end $$;

-- ---------- accounts ----------
create function public.mc_signup(p_name text, p_pass text) returns jsonb language plpgsql security definer set search_path to '' as $$ declare u bigint; begin
  if p_name is null or p_name !~ '^[A-Za-z0-9_]{3,20}$' then raise exception 'names are 3 to 20 letters, numbers or _'; end if;
  if p_name ~* '^(admin|moderator|system|microcreator)' then raise exception 'that name is taken'; end if;
  perform public.mc_pass_ok(p_pass);
  if exists (select 1 from public.mc_users where lower(name) = lower(p_name)) then raise exception 'that name is taken'; end if;
  perform public.mc_hit('new:' || public.mc_ip(), 5, interval '1 day');
  begin insert into public.mc_users (name, pass) values (p_name, extensions.crypt(p_pass, extensions.gen_salt('bf', 10))) returning id into u;
  exception when unique_violation then raise exception 'that name is taken'; end;
  return public.mc_open(u); end $$;

-- failures are returned, not raised: raising would roll back the counted try
create function public.mc_login(p_name text, p_pass text) returns jsonb language plpgsql security definer set search_path to '' as $$
declare x public.mc_users; k text := 'in:' || lower(left(coalesce(p_name, ''), 20)); ip text := 'in:' || public.mc_ip(); begin
  if (select count(*) from public.mc_tries where key = k and at > now() - interval '10 minutes') >= 8
    or (select count(*) from public.mc_tries where key = ip and at > now() - interval '10 minutes') >= 30 then return jsonb_build_object('error', 'too many tries, wait 10 minutes'); end if;
  select * into x from public.mc_users where lower(name) = lower(p_name);
  if x.id is null or coalesce(p_pass, '') = '' or octet_length(p_pass) > 72 or x.pass is distinct from extensions.crypt(p_pass, x.pass) then
    insert into public.mc_tries (key) values (k), (ip); return jsonb_build_object('error', 'wrong name or password'); end if;
  if x.banned then return jsonb_build_object('error', 'this account is banned'); end if;
  delete from public.mc_tries where key = k; return public.mc_open(x.id); end $$;

create function public.mc_logout(p_token text) returns void language sql security definer set search_path to '' as $$ delete from public.mc_sessions where token = public.mc_sha(coalesce(p_token, '')) $$;

create function public.mc_password(p_token text, p_old text, p_new text) returns jsonb language plpgsql security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); k text := 'pw:' || u; begin
  if (select count(*) from public.mc_tries where key = k and at > now() - interval '10 minutes') >= 8 then return jsonb_build_object('error', 'too many tries, wait 10 minutes'); end if;
  if not exists (select 1 from public.mc_users where id = u and pass = extensions.crypt(coalesce(p_old, ''), pass)) then insert into public.mc_tries (key) values (k); return jsonb_build_object('error', 'the old password is wrong'); end if;
  perform public.mc_pass_ok(p_new);
  update public.mc_users set pass = extensions.crypt(p_new, extensions.gen_salt('bf', 10)) where id = u;
  delete from public.mc_sessions where usr = u; return public.mc_open(u); end $$;

-- removes the account with its nations, citizenships and sessions
create function public.mc_delete(p_token text, p_pass text) returns jsonb language plpgsql security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); k text := 'pw:' || u; begin
  if (select count(*) from public.mc_tries where key = k and at > now() - interval '10 minutes') >= 8 then return jsonb_build_object('error', 'too many tries, wait 10 minutes'); end if;
  if not exists (select 1 from public.mc_users where id = u and pass = extensions.crypt(coalesce(p_pass, ''), pass)) then insert into public.mc_tries (key) values (k); return jsonb_build_object('error', 'wrong password'); end if;
  delete from public.mc_users where id = u; return jsonb_build_object('ok', true); end $$;

create function public.mc_me(p_token text) returns jsonb language plpgsql stable security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); begin
  return jsonb_build_object('name', (select name from public.mc_users where id = u),
    'nations', coalesce((select jsonb_agg(jsonb_build_object('code', n.code, 'name', n.name, 'listed', n.listed, 'open', n.open, 'hidden', n.hidden, 'thumb', n.thumb,
      'pending', (select count(*) from public.mc_members m where m.nation = n.id and m.status = 'pending')) order by n.id) from public.mc_nations n where n.owner = u), '[]'),
    'passes', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'code', n.code, 'nation', n.name, 'thumb', n.thumb, 'name', m.name, 'role', m.role, 'no', m.no, 'status', m.status, 'since', m.decided) order by m.id desc)
      from public.mc_members m join public.mc_nations n on n.id = m.nation where m.usr = u and not n.hidden), '[]')); end $$;

-- ---------- nations ----------
create function public.mc_publish(p_token text, p_code text, p_data jsonb, p_listed boolean, p_open boolean) returns jsonb language plpgsql security definer set search_path to '' as $$
declare u bigint := public.mc_auth(p_token); n bigint; c text; nm text := public.mc_line(p_data->>'name', 60); mo text := public.mc_line(p_data->'info'->>'motto', 120); th jsonb; a text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; begin
  if p_data is null or jsonb_typeof(p_data) <> 'object' or jsonb_typeof(p_data->'flag'->'layers') is distinct from 'array' then raise exception 'that is not a nation'; end if;
  if octet_length(p_data::text) > 600000 then raise exception 'too big to put online, use smaller pictures on the flag'; end if;
  if nm = '' then raise exception 'give your nation a name first'; end if;
  perform public.mc_hit('pub:' || u, 60, interval '1 hour');
  th := jsonb_build_object('name', nm, 'flag', p_data->'flag', 'arms', p_data->'arms', 'images', p_data->'images');
  if octet_length(th::text) > 40000 then th := th - 'images'; end if;
  if octet_length(th::text) > 40000 then th := jsonb_build_object('name', nm, 'flag', jsonb_build_object('layers', '[]'::jsonb)); end if;
  if p_code is not null then
    n := public.mc_mine(p_token, p_code);
    update public.mc_nations set name = nm, motto = mo, data = p_data, thumb = th, listed = coalesce(p_listed, false), open = coalesce(p_open, true), updated = now() where id = n returning code into c;
  else
    if (select count(*) from public.mc_nations where owner = u) >= 5 then raise exception 'you can have 5 nations online'; end if;
    select string_agg(substr(a, 1 + get_byte(b, i) % 32, 1), '') into c from (select extensions.gen_random_bytes(8) b) q, generate_series(0, 7) i;
    insert into public.mc_nations (code, owner, name, motto, data, thumb, listed, open) values (c, u, nm, mo, p_data, th, coalesce(p_listed, false), coalesce(p_open, true));
  end if;
  return jsonb_build_object('code', c); end $$;

create function public.mc_unpublish(p_token text, p_code text) returns void language plpgsql security definer set search_path to '' as $$ declare n bigint := public.mc_mine(p_token, p_code); begin
  delete from public.mc_nations where id = n; end $$;

create function public.mc_browse(p_text text, p_before bigint) returns jsonb language sql stable security definer set search_path to '' as $$
  select coalesce(jsonb_agg(jsonb_build_object('id', q.id, 'code', q.code, 'name', q.name, 'motto', q.motto, 'thumb', q.thumb, 'people', q.people) order by q.id desc), '[]') from (
    select n.id, n.code, n.name, n.motto, n.thumb, (select count(*) from public.mc_members m where m.nation = n.id and m.status = 'citizen') people from public.mc_nations n
    where n.listed and not n.hidden and (p_before is null or n.id < p_before) and (coalesce(p_text, '') = '' or strpos(lower(n.name), lower(left(p_text, 60))) > 0) order by n.id desc limit 20) q $$;

create function public.mc_nation(p_token text, p_code text) returns jsonb language plpgsql stable security definer set search_path to '' as $$ declare n bigint := public.mc_find(p_code); u bigint; begin
  if p_token is not null then u := public.mc_auth(p_token); end if;
  return (select jsonb_build_object('code', x.code, 'data', x.data, 'open', x.open, 'by', o.name, 'mine', x.owner = u,
    'people', (select count(*) from public.mc_members m where m.nation = n and m.status = 'citizen'), 'status', (select m.status from public.mc_members m where m.nation = n and m.usr = u))
    from public.mc_nations x join public.mc_users o on o.id = x.owner where x.id = n); end $$;

create function public.mc_report(p_token text, p_code text, p_why text) returns void language plpgsql security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); n bigint := public.mc_find(p_code); begin
  perform public.mc_hit('rep:' || u, 10, interval '1 day');
  insert into public.mc_reports (nation, usr, why) values (n, u, public.mc_line(p_why, 500)); end $$;

-- ---------- citizenship ----------
-- with a token it lands on your account. without one (the website form) you get a receipt to check later.
create function public.mc_apply(p_token text, p_code text, p_name text, p_why text) returns jsonb language plpgsql security definer set search_path to '' as $$
declare n bigint := public.mc_find(p_code); u bigint; r text; nm text := public.mc_line(p_name, 40); s text; begin
  if p_token is not null then u := public.mc_auth(p_token); end if;
  if nm = '' then raise exception 'write a name first'; end if;
  if not (select open from public.mc_nations where id = n) then raise exception 'this nation is not taking new citizens right now'; end if;
  if u is not null then
    select status into s from public.mc_members where nation = n and usr = u;
    if s in ('pending', 'citizen') then return jsonb_build_object('status', s); end if;
  end if;
  perform public.mc_hit('app:' || coalesce(u::text, public.mc_ip()), 10, interval '1 day');
  if (select count(*) from public.mc_members where nation = n and status = 'pending') >= 200 then raise exception 'too many people are waiting already, try later'; end if;
  if u is not null then
    insert into public.mc_members (nation, usr, name, why) values (n, u, nm, public.mc_line(p_why, 400))
      on conflict (nation, usr) where usr is not null do update set status = 'pending', name = excluded.name, why = excluded.why, created = now(), decided = null;
  else
    r := encode(extensions.gen_random_bytes(12), 'hex');
    insert into public.mc_members (nation, receipt, name, why) values (n, public.mc_sha(r), nm, public.mc_line(p_why, 400));
  end if;
  return jsonb_build_object('status', 'pending', 'receipt', r); end $$;

create function public.mc_check(p_receipt text) returns jsonb language plpgsql stable security definer set search_path to '' as $$ declare j jsonb; begin
  select jsonb_build_object('status', m.status, 'name', m.name, 'role', m.role, 'no', m.no, 'nation', n.name) into j
    from public.mc_members m join public.mc_nations n on n.id = m.nation where m.receipt = public.mc_sha(coalesce(p_receipt, '')) and not n.hidden;
  if j is null then raise exception 'no application with that receipt'; end if; return j; end $$;

-- owners see everything, citizens see each other's name, role and number, nobody else sees anything
create function public.mc_people(p_token text, p_code text) returns jsonb language plpgsql stable security definer set search_path to '' as $$
declare u bigint := public.mc_auth(p_token); n bigint; own boolean; begin
  select id, owner = u into n, own from public.mc_nations where code = upper(btrim(coalesce(p_code, '')));
  if n is null or not (own or exists (select 1 from public.mc_members where nation = n and usr = u and status = 'citizen')) then raise exception 'only citizens can see this'; end if;
  return coalesce((select jsonb_agg(case when own then jsonb_build_object('id', m.id, 'name', m.name, 'role', m.role, 'no', m.no, 'status', m.status, 'why', m.why, 'at', m.created, 'since', m.decided)
    else jsonb_build_object('name', m.name, 'role', m.role, 'no', m.no) end order by m.no nulls first, m.id)
    from public.mc_members m where m.nation = n and (m.status = 'citizen' or (own and m.status = 'pending'))), '[]'); end $$;

create function public.mc_decide(p_token text, p_id bigint, p_ok boolean, p_role text) returns jsonb language plpgsql security definer set search_path to '' as $$
declare u bigint := public.mc_auth(p_token); n bigint; k int; begin
  select m.nation into n from public.mc_members m join public.mc_nations x on x.id = m.nation where m.id = p_id and x.owner = u and m.status = 'pending' for update of m;
  if n is null then raise exception 'that application is gone'; end if;
  if p_ok then update public.mc_nations set next_no = next_no + 1 where id = n returning next_no - 1 into k; end if;
  update public.mc_members set status = case when p_ok then 'citizen' else 'rejected' end, no = k, role = coalesce(nullif(public.mc_line(p_role, 40), ''), 'citizen'), decided = now() where id = p_id;
  return jsonb_build_object('no', k); end $$;

create function public.mc_role(p_token text, p_id bigint, p_role text) returns void language plpgsql security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); begin
  update public.mc_members m set role = coalesce(nullif(public.mc_line(p_role, 40), ''), 'citizen') from public.mc_nations x where m.id = p_id and x.id = m.nation and x.owner = u and m.status = 'citizen';
  if not found then raise exception 'that citizen is gone'; end if; end $$;

-- the owner can remove a citizen, and anyone can leave or cancel
create function public.mc_remove(p_token text, p_id bigint) returns void language plpgsql security definer set search_path to '' as $$ declare u bigint := public.mc_auth(p_token); begin
  delete from public.mc_members m using public.mc_nations x where m.id = p_id and x.id = m.nation and (x.owner = u or m.usr = u);
  if not found then raise exception 'that citizen is gone'; end if; end $$;

revoke execute on function public.mc_sha(text), public.mc_ip(), public.mc_hit(text, int, interval), public.mc_auth(text), public.mc_open(bigint), public.mc_pass_ok(text), public.mc_line(text, int), public.mc_find(text), public.mc_mine(text, text) from public, anon, authenticated;
