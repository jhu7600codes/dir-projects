-- older app versions left default fields out of bulk upserts, which postgrest fills with null
create or replace function public.fill_message_defaults() returns trigger language plpgsql set search_path = '' as $$
begin
    new.attachments := coalesce(new.attachments, '[]');
    new.hidden := coalesce(new.hidden, false);
    new.status := coalesce(new.status, 'done');
    new.content := coalesce(new.content, '');
    return new;
end; $$;
create or replace trigger messages_fill_defaults before insert or update on public.messages for each row execute function public.fill_message_defaults();
create or replace function public.fill_memory_defaults() returns trigger language plpgsql set search_path = '' as $$
begin
    new.pinned := coalesce(new.pinned, false);
    new.kind := coalesce(new.kind, 'chat');
    new.notes := coalesce(new.notes, '');
    new.chat_name := coalesce(new.chat_name, '');
    return new;
end; $$;
create or replace trigger memory_fill_defaults before insert or update on public.memory_entries for each row execute function public.fill_memory_defaults();
