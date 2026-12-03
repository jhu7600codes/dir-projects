-- krala key transfers: encrypted bundles, readable by id only, 24h
create table if not exists public.transfers (
    id text primary key,
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    data text not null,
    created_at bigint not null,
    expires_at bigint not null
);
alter table public.transfers enable row level security;
create policy "own transfers: insert" on public.transfers for insert to authenticated with check ((select auth.uid()) = user_id);
create or replace function public.get_transfer(transfer_id text)
returns text language sql stable security definer set search_path = ''
as $$ select t.data from public.transfers t where t.id = transfer_id and t.expires_at > (extract(epoch from now()) * 1000)::bigint $$;
grant execute on function public.get_transfer(text) to anon, authenticated;
