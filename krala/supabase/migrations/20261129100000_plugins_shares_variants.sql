-- plugins sync, message variants (regenerate keeps old answers), pinned memory, shared chats

create table if not exists public.plugins (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null, name text not null, description text not null default '', instructions text not null default '',
    web boolean not null default false, enabled boolean not null default true,
    created_at bigint not null, updated_at bigint not null, deleted boolean not null default false,
    primary key (user_id, id)
);
alter table public.plugins enable row level security;
create policy "own rows: select" on public.plugins for select to authenticated using ((select auth.uid()) = user_id);
create policy "own rows: insert" on public.plugins for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "own rows: update" on public.plugins for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create index if not exists plugins_user_updated on public.plugins (user_id, updated_at);
create or replace trigger plugins_keep_newest before update on public.plugins for each row execute function public.keep_newest();
alter publication supabase_realtime add table public.plugins;

alter table public.messages add column if not exists variant_group text;
alter table public.messages add column if not exists hidden boolean not null default false;
alter table public.memory_entries add column if not exists pinned boolean not null default false;

create table if not exists public.shared_chats (
    id text primary key,
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    title text not null default '',
    data jsonb not null,
    created_at bigint not null
);
alter table public.shared_chats enable row level security;
create policy "own shares: select" on public.shared_chats for select to authenticated using ((select auth.uid()) = user_id);
create policy "own shares: insert" on public.shared_chats for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "own shares: remove" on public.shared_chats for delete to authenticated using ((select auth.uid()) = user_id);
-- anyone with the link reads one shared chat by id; nobody can list them
create or replace function public.get_shared_chat(share_id text)
returns table (title text, data jsonb, created_at bigint)
language sql stable security definer set search_path = ''
as $$ select s.title, s.data, s.created_at from public.shared_chats s where s.id = share_id $$;
grant execute on function public.get_shared_chat(text) to anon, authenticated;
