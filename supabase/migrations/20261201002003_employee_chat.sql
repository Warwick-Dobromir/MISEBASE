-- AVELOR employee messaging: server-authoritative conversations, messages and receipts.
-- Identity remains owned by ADR-011; this migration only references the existing auth/identity model.

create table if not exists public.chat_conversations (
  id uuid primary key default gen_random_uuid(),
  kind text not null check (kind in ('DIRECT','WORKSPACE_GROUP')),
  title text,
  organization_id uuid references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  created_by uuid not null references auth.users(id),
  direct_key text unique,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check ((kind='DIRECT' and organization_id is null and store_id is null and title is null)
      or (kind='WORKSPACE_GROUP' and organization_id is not null and length(trim(coalesce(title,''))) between 1 and 80)),
  check (store_id is null or organization_id is not null)
);
create index if not exists chat_conversations_updated_idx on public.chat_conversations(updated_at desc);

create table if not exists public.chat_conversation_members (
  conversation_id uuid not null references public.chat_conversations(id) on delete cascade,
  account_id uuid not null references auth.users(id) on delete cascade,
  joined_at timestamptz not null default now(),
  last_read_at timestamptz,
  primary key(conversation_id,account_id)
);
create index if not exists chat_members_account_idx on public.chat_conversation_members(account_id,conversation_id);

create table if not exists public.chat_messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.chat_conversations(id) on delete cascade,
  client_message_id uuid not null,
  sender_account_id uuid not null references auth.users(id),
  body text not null check (length(trim(body)) between 1 and 10000),
  created_at timestamptz not null default now(),
  unique(sender_account_id,client_message_id)
);
create index if not exists chat_messages_conversation_created_idx on public.chat_messages(conversation_id,created_at desc,id desc);

alter table public.chat_conversations enable row level security;
alter table public.chat_conversation_members enable row level security;
alter table public.chat_messages enable row level security;
revoke all on public.chat_conversations,public.chat_conversation_members,public.chat_messages from anon,authenticated;

create or replace function public.chat_is_active_member(p_account uuid,p_org uuid,p_store uuid default null)
returns boolean language sql stable security definer set search_path=public,auth
as $$
 select exists(
   select 1 from public.identity_memberships m
   join public.identity_organizations o on o.id=m.organization_id and o.status='ACTIVE'
   join public.identity_profiles p on p.id=m.account_id and p.status='ACTIVE'
   where m.account_id=p_account and m.organization_id=p_org and m.status='ACTIVE'
     and (p_store is null or m.store_id is null or m.store_id=p_store)
     and (p_store is null or exists(select 1 from public.identity_stores s
       where s.id=p_store and s.organization_id=p_org and s.status='ACTIVE'))
 );
$$;

create or replace function public.search_chat_people(p_organization_id uuid,p_store_id uuid default null,p_query text default '')
returns jsonb language plpgsql stable security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid(); v_query text:=lower(trim(coalesce(p_query,'')));
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 if not public.chat_is_active_member(v_user,p_organization_id,p_store_id) then raise exception 'CHAT_SCOPE_DENIED'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object(
   'accountId',p.id,'displayName',p.display_name,'avatarUrl',p.avatar_url,
   'roles',coalesce((select jsonb_agg(distinct r.name) from public.identity_memberships m
      join public.identity_membership_roles mr on mr.membership_id=m.id
      join public.identity_roles r on r.id=mr.role_id and r.active
      where m.account_id=p.id and m.organization_id=p_organization_id and m.status='ACTIVE'),'[]'::jsonb)
 ) order by p.display_name)
 from public.identity_profiles p
 where p.status='ACTIVE' and p.id<>v_user
   and exists(select 1 from public.identity_memberships m where m.account_id=p.id
     and m.organization_id=p_organization_id and m.status='ACTIVE'
     and (p_store_id is null or m.store_id is null or m.store_id=p_store_id))
   and (v_query='' or p.display_name ilike '%'||v_query||'%')
 limit 100), '[]'::jsonb);
end;
$$;

create or replace function public.create_chat_conversation(
 p_kind text,p_title text default null,p_participant_ids uuid[] default '{}',
 p_organization_id uuid default null,p_store_id uuid default null
) returns jsonb language plpgsql security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid(); v_id uuid; v_ids uuid[]; v_key text; v_row public.chat_conversations;
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 if p_kind not in ('DIRECT','WORKSPACE_GROUP') then raise exception 'CHAT_KIND_INVALID'; end if;
 select array_agg(distinct x order by x) into v_ids
 from unnest(coalesce(p_participant_ids,'{}')||array[v_user]) x;
 if p_kind='DIRECT' then
   if cardinality(v_ids)<>2 or p_organization_id is null then raise exception 'DIRECT_CHAT_REQUIRES_TWO_MEMBERS'; end if;
   if not public.chat_is_active_member(v_user,p_organization_id,p_store_id)
      or exists(select 1 from unnest(v_ids) x where not public.chat_is_active_member(x,p_organization_id,p_store_id)) then
     raise exception 'CHAT_MEMBER_NOT_ACTIVE';
   end if;
   v_key:=encode(digest(array_to_string(v_ids,':'),'sha256'),'hex');
   select * into v_row from public.chat_conversations where direct_key=v_key;
   if found then
     if not exists(select 1 from public.chat_conversation_members where conversation_id=v_row.id and account_id=v_user) then
       raise exception 'CHAT_ACCESS_DENIED';
     end if;
     return jsonb_build_object('id',v_row.id,'kind',v_row.kind,'title',v_row.title);
   end if;
 else
   if p_organization_id is null or length(trim(coalesce(p_title,''))) not between 1 and 80 then raise exception 'CHAT_GROUP_INVALID'; end if;
   if not public.chat_is_active_member(v_user,p_organization_id,p_store_id) then raise exception 'CHAT_SCOPE_DENIED'; end if;
   if cardinality(v_ids)<2 or cardinality(v_ids)>100 then raise exception 'CHAT_MEMBER_COUNT_INVALID'; end if;
   if exists(select 1 from unnest(v_ids) x where not public.chat_is_active_member(x,p_organization_id,p_store_id)) then
     raise exception 'CHAT_MEMBER_NOT_ACTIVE';
   end if;
 end if;
 insert into public.chat_conversations(kind,title,organization_id,store_id,created_by,direct_key)
 values(p_kind,case when p_kind='DIRECT' then null else trim(p_title) end,
   case when p_kind='DIRECT' then null else p_organization_id end,
   case when p_kind='DIRECT' then null else p_store_id end,v_user,v_key)
 returning * into v_row;
 insert into public.chat_conversation_members(conversation_id,account_id)
 select v_row.id,x from unnest(v_ids) x;
 return jsonb_build_object('id',v_row.id,'kind',v_row.kind,'title',v_row.title);
end;
$$;

create or replace function public.list_chat_conversations(p_organization_id uuid default null,p_store_id uuid default null,p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid();
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 return coalesce((select jsonb_agg(row_data order by updated_at desc) from (
   select c.updated_at,jsonb_build_object(
     'id',c.id,'kind',c.kind,'title',c.title,'organizationId',c.organization_id,'storeId',c.store_id,
     'createdBy',c.created_by,'createdAt',extract(epoch from c.created_at)*1000,
     'updatedAt',extract(epoch from c.updated_at)*1000,
     'participantAccountIds',(select jsonb_agg(m.account_id) from public.chat_conversation_members m where m.conversation_id=c.id),
     'lastMessage',(select jsonb_build_object('body',msg.body,'senderId',msg.sender_account_id,'createdAt',extract(epoch from msg.created_at)*1000)
       from public.chat_messages msg where msg.conversation_id=c.id order by msg.created_at desc,msg.id desc limit 1),
     'unreadCount',(select count(*) from public.chat_messages msg
       where msg.conversation_id=c.id and msg.sender_account_id<>v_user
         and msg.created_at>coalesce(mine.last_read_at,'epoch'::timestamptz))
   ) row_data
   from public.chat_conversations c
   join public.chat_conversation_members mine on mine.conversation_id=c.id and mine.account_id=v_user
   where (c.kind='DIRECT' or (c.organization_id=p_organization_id and (c.store_id is null or c.store_id=p_store_id)
     and public.chat_is_active_member(v_user,c.organization_id,c.store_id)))
   order by c.updated_at desc limit greatest(1,least(coalesce(p_limit,100),200))
 ) q), '[]'::jsonb);
end;
$$;

create or replace function public.list_chat_messages(p_conversation_id uuid,p_before timestamptz default null,p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid();
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 if not exists(select 1 from public.chat_conversation_members where conversation_id=p_conversation_id and account_id=v_user) then
   raise exception 'CHAT_ACCESS_DENIED';
 end if;
 return coalesce((select jsonb_agg(jsonb_build_object(
   'id',m.id,'clientMessageId',m.client_message_id,'conversationId',m.conversation_id,
   'senderAccountId',m.sender_account_id,'body',m.body,'createdAt',extract(epoch from m.created_at)*1000,
   'state',case when m.sender_account_id=v_user then 'SENT'
     when exists(select 1 from public.chat_conversation_members mine where mine.conversation_id=m.conversation_id
       and mine.account_id=v_user and mine.last_read_at>=m.created_at) then 'READ' else 'DELIVERED' end
 ) order by m.created_at,m.id) from (
   select * from public.chat_messages where conversation_id=p_conversation_id
     and (p_before is null or created_at<p_before)
   order by created_at desc,id desc limit greatest(1,least(coalesce(p_limit,100),200))
 ) m), '[]'::jsonb);
end;
$$;

create or replace function public.send_chat_message(p_conversation_id uuid,p_client_message_id uuid,p_body text)
returns jsonb language plpgsql security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid(); v_message public.chat_messages;
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 if length(trim(coalesce(p_body,''))) not between 1 and 10000 then raise exception 'CHAT_MESSAGE_INVALID'; end if;
 if not exists(select 1 from public.chat_conversation_members where conversation_id=p_conversation_id and account_id=v_user) then
   raise exception 'CHAT_ACCESS_DENIED';
 end if;
 insert into public.chat_messages(conversation_id,client_message_id,sender_account_id,body)
 values(p_conversation_id,p_client_message_id,v_user,trim(p_body))
 on conflict(sender_account_id,client_message_id) do nothing
 returning * into v_message;
 if v_message.id is null then
   select * into v_message from public.chat_messages
   where sender_account_id=v_user and client_message_id=p_client_message_id;
   if v_message.conversation_id<>p_conversation_id or v_message.body<>trim(p_body) then
     raise exception 'CHAT_IDEMPOTENCY_CONFLICT';
   end if;
 end if;
 update public.chat_conversations set updated_at=greatest(updated_at,v_message.created_at) where id=p_conversation_id;
 return jsonb_build_object('id',v_message.id,'clientMessageId',v_message.client_message_id,
   'conversationId',v_message.conversation_id,'senderAccountId',v_message.sender_account_id,
   'body',v_message.body,'createdAt',extract(epoch from v_message.created_at)*1000,'state','SENT');
end;
$$;

create or replace function public.mark_chat_conversation_read(p_conversation_id uuid)
returns void language plpgsql security definer set search_path=public,auth
as $$
begin
 if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
 update public.chat_conversation_members set last_read_at=now()
 where conversation_id=p_conversation_id and account_id=auth.uid();
 if not found then raise exception 'CHAT_ACCESS_DENIED'; end if;
end;
$$;

create or replace function public.search_chat_messages(p_organization_id uuid,p_store_id uuid default null,p_query text default '',p_limit integer default 50)
returns jsonb language plpgsql stable security definer set search_path=public,auth
as $$
declare v_user uuid:=auth.uid(); v_query text:=trim(coalesce(p_query,''));
begin
 if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
 if length(v_query)<2 then return '[]'::jsonb; end if;
 return coalesce((select jsonb_agg(jsonb_build_object(
   'id',m.id,'conversationId',m.conversation_id,'senderAccountId',m.sender_account_id,
   'body',m.body,'createdAt',extract(epoch from m.created_at)*1000,'conversationTitle',c.title
 ) order by m.created_at desc) from (
   select * from public.chat_messages where body ilike '%'||v_query||'%'
   order by created_at desc limit greatest(1,least(coalesce(p_limit,50),100))
 ) m join public.chat_conversations c on c.id=m.conversation_id
 join public.chat_conversation_members mine on mine.conversation_id=c.id and mine.account_id=v_user
 where c.kind='DIRECT' or (c.organization_id=p_organization_id and (c.store_id is null or c.store_id=p_store_id)
   and public.chat_is_active_member(v_user,c.organization_id,c.store_id))), '[]'::jsonb);
end;
$$;

revoke all on function public.chat_is_active_member(uuid,uuid,uuid) from public,anon,authenticated;
revoke all on function public.search_chat_people(uuid,uuid,text) from public,anon;
revoke all on function public.create_chat_conversation(text,text,uuid[],uuid,uuid) from public,anon;
revoke all on function public.list_chat_conversations(uuid,uuid,integer) from public,anon;
revoke all on function public.list_chat_messages(uuid,timestamptz,integer) from public,anon;
revoke all on function public.send_chat_message(uuid,uuid,text) from public,anon;
revoke all on function public.mark_chat_conversation_read(uuid) from public,anon;
revoke all on function public.search_chat_messages(uuid,uuid,text,integer) from public,anon;
grant execute on function public.search_chat_people(uuid,uuid,text) to authenticated;
grant execute on function public.create_chat_conversation(text,text,uuid[],uuid,uuid) to authenticated;
grant execute on function public.list_chat_conversations(uuid,uuid,integer) to authenticated;
grant execute on function public.list_chat_messages(uuid,timestamptz,integer) to authenticated;
grant execute on function public.send_chat_message(uuid,uuid,text) to authenticated;
grant execute on function public.mark_chat_conversation_read(uuid) to authenticated;
grant execute on function public.search_chat_messages(uuid,uuid,text,integer) to authenticated;

notify pgrst,'reload schema';
