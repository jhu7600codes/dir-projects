-- run on a throwaway local database, never on the real one
set role anon;
do $$
declare a text; b text; c text; code text; j jsonb; r text; e text; i int; good jsonb := '{"name":"Testland","info":{"motto":"hi"},"flag":{"layers":[]},"arms":null,"images":{}}';
begin
  a := public.mc_signup('alice', 'password1')->>'token'; b := public.mc_signup('bob_', 'password2')->>'token'; c := public.mc_signup('carol', 'password3')->>'token';
  assert length(a) = 64;
  begin perform public.mc_signup('ALICE', 'password1'); assert false, 'dupe name'; exception when raise_exception then null; end;
  begin perform public.mc_signup('dave', 'short'); assert false, 'short pass'; exception when raise_exception then null; end;
  assert public.mc_login('Alice', 'password1') ? 'token'; assert public.mc_login('alice', 'nope') ? 'error'; assert public.mc_login('ghost', null) ? 'error';
  -- locked tables and helpers
  begin perform 1 from public.mc_users; assert false, 'table readable'; exception when insufficient_privilege then null; end;
  begin perform 1 from public.mc_members; assert false, 'table readable'; exception when insufficient_privilege then null; end;
  begin perform public.mc_open(1); assert false, 'mc_open callable'; exception when insufficient_privilege then null; end;
  begin perform public.mc_auth(a); assert false, 'mc_auth callable'; exception when insufficient_privilege then null; end;
  -- publish
  code := public.mc_publish(a, null, good, true, true)->>'code'; assert code ~ '^[A-Z2-9]{8}$', code;
  assert public.mc_publish(a, code, good || '{"name":"Newland"}', true, true)->>'code' = code;
  begin perform public.mc_publish(b, code, good, true, true); assert false, 'bob overwrote alice'; exception when raise_exception then null; end;
  begin perform public.mc_unpublish(b, code); assert false, 'bob deleted alice'; exception when raise_exception then null; end;
  begin perform public.mc_publish(a, null, '{"name":"x"}', true, true); assert false, 'junk'; exception when raise_exception then null; end;
  begin perform public.mc_publish(a, null, good || jsonb_build_object('x', repeat('y', 700000)), true, true); assert false, 'huge'; exception when raise_exception then null; end;
  assert public.mc_browse('newl', null)->0->>'code' = code; assert public.mc_browse('%', null) = '[]';
  assert (public.mc_nation(a, lower(code))->>'mine')::boolean; assert not (public.mc_nation(b, code)->>'mine')::boolean; assert public.mc_nation(null, code)->>'by' = 'alice';
  -- apply, decide
  assert public.mc_apply(b, code, E'Bob\n<b>', 'pls')->>'status' = 'pending'; assert public.mc_apply(b, code, 'Bob', 'again')->>'status' = 'pending';
  r := public.mc_apply(null, code, 'Web Person', 'from the site')->>'receipt'; assert length(r) = 24; assert public.mc_check(r)->>'status' = 'pending';
  begin perform public.mc_people(b, code); assert false, 'pending bob sees people'; exception when raise_exception then null; end;
  j := public.mc_people(a, code); assert jsonb_array_length(j) = 2; assert (public.mc_me(a)->'nations'->0->>'pending')::int = 2;
  begin perform public.mc_decide(b, (j->0->>'id')::bigint, true, ''); assert false, 'bob approved himself'; exception when raise_exception then null; end;
  begin perform public.mc_role(b, (j->0->>'id')::bigint, 'king'); assert false, 'bob crowned himself'; exception when raise_exception then null; end;
  begin perform public.mc_remove(c, (j->0->>'id')::bigint); assert false, 'carol removed bob'; exception when raise_exception then null; end;
  for i in 0..1 loop perform public.mc_decide(a, (j->i->>'id')::bigint, true, 'minister'); end loop;
  begin perform public.mc_decide(a, (j->0->>'id')::bigint, false, ''); assert false, 'decided twice'; exception when raise_exception then null; end;
  assert public.mc_check(r)->>'status' = 'citizen'; assert public.mc_me(b)->'passes'->0->>'role' = 'minister';
  j := public.mc_people(b, code); assert jsonb_array_length(j) = 2; assert not (j->0 ? 'why') and not (j->0 ? 'id'), 'citizen sees private fields';
  assert (j->0->>'no')::int = 1 and (j->1->>'no')::int = 2;
  begin perform public.mc_people(c, code); assert false, 'stranger sees people'; exception when raise_exception then null; end;
  -- closed, reports, leaving
  perform public.mc_publish(a, code, good, false, false); assert public.mc_browse('', null) = '[]';
  begin perform public.mc_apply(c, code, 'Carol', ''); assert false, 'closed'; exception when raise_exception then null; end;
  perform public.mc_report(c, code, 'test'); perform public.mc_remove(b, (public.mc_me(b)->'passes'->0->>'id')::bigint); assert public.mc_me(b)->'passes' = '[]';
  -- password, logout, delete
  assert public.mc_password(a, 'wrong', 'password9') ? 'error'; a := public.mc_password(a, 'password1', 'password9')->>'token'; assert public.mc_login('alice', 'password1') ? 'error';
  assert public.mc_delete(a, 'wrong') ? 'error'; assert public.mc_delete(a, 'password9') ? 'ok';
  begin perform public.mc_nation(null, code); assert false, 'nation outlived its owner'; exception when raise_exception then null; end;
  begin perform public.mc_me(a); assert false, 'session outlived account'; exception when raise_exception then null; end;
  perform public.mc_logout(b); begin perform public.mc_me(b); assert false, 'logged out'; exception when raise_exception then null; end;
  for i in 1..8 loop assert public.mc_login('carol', 'bad')->>'error' like 'wrong%'; end loop; assert public.mc_login('carol', 'password3')->>'error' like 'too many%';
  raise notice 'ALL OK';
end $$;
