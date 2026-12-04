-- Identity administration API completion: organization/store lifecycle, invitations,
-- cross-store membership assignment, and durable public avatar objects.
create or replace function public.identity_is_member(p_org uuid)
returns boolean language sql stable security definer set search_path = public, auth
as $$
  select exists (
    select 1 from public.identity_memberships m
    join public.identity_organizations o on o.id=m.organization_id
    where m.account_id=auth.uid() and m.organization_id=p_org
      and m.status='ACTIVE' and o.status='ACTIVE'
  );
$$;

create or replace function public.identity_has_permission(p_org uuid,p_store uuid,p_permission text)
returns boolean language sql stable security definer set search_path = public, auth
as $$
  select exists (
    select 1
    from public.identity_memberships m
    join public.identity_organizations o on o.id=m.organization_id and o.status='ACTIVE'
    left join public.identity_stores s on s.id=p_store and s.organization_id=p_org
    join public.identity_membership_roles mr on mr.membership_id=m.id
    join public.identity_roles r on r.id=mr.role_id and r.active
    join public.identity_role_permissions rp on rp.role_id=r.id
    where m.account_id=auth.uid()
      and m.organization_id=p_org and m.status='ACTIVE'
      and (m.store_id is null or m.store_id=p_store)
      and (r.store_id is null or r.store_id=p_store)
      and (p_store is null or (s.id is not null and s.status='ACTIVE'))
      and rp.permission_code=p_permission
  );
$$;

create or replace function public.create_identity_organization(p_organization_name text,p_initial_store_name text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_user uuid:=auth.uid(); v_org uuid; v_store uuid; v_role uuid; v_slug text;
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  if not exists(select 1 from public.identity_profiles where id=v_user and status='ACTIVE') then
    raise exception 'PROFILE_NOT_INITIALIZED';
  end if;
  if length(trim(coalesce(p_organization_name,''))) not between 1 and 120
     or length(trim(coalesce(p_initial_store_name,''))) not between 1 and 120 then raise exception 'INVALID_INPUT'; end if;
  v_slug:=regexp_replace(lower(trim(p_organization_name)),'[^a-z0-9]+','-','g');
  v_slug:=trim(both '-' from v_slug)||'-'||substr(encode(gen_random_bytes(6),'hex'),1,8);
  insert into public.identity_organizations(name,slug) values(trim(p_organization_name),v_slug) returning id into v_org;
  insert into public.identity_stores(organization_id,name,code) values(v_org,trim(p_initial_store_name),'STORE-001') returning id into v_store;
  insert into public.identity_memberships(account_id,organization_id,store_id,status,joined_at)
    values(v_user,v_org,null,'ACTIVE',now()),(v_user,v_org,v_store,'ACTIVE',now());
  insert into public.identity_roles(organization_id,code,name) values(v_org,'OWNER','所有者') returning id into v_role;
  insert into public.identity_membership_roles(membership_id,role_id)
    select id,v_role from public.identity_memberships where account_id=v_user and organization_id=v_org;
  insert into public.identity_role_permissions(role_id,permission_code)
    select v_role,unnest(array[
      'organization.manage','store.manage','members.read','members.invite','members.manage',
      'roles.manage','profile.manage','chat.read','chat.send','inventory.read','inventory.write',
      'kitchen.read','kitchen.write','frontoffice.read','frontoffice.write'
    ]);
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.update_identity_organization(p_organization_id uuid,p_name text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if length(trim(coalesce(p_name,''))) not between 1 and 120 then raise exception 'INVALID_INPUT'; end if;
  if not public.identity_has_permission(p_organization_id,null,'organization.manage') then raise exception 'PERMISSION_DENIED'; end if;
  update public.identity_organizations set name=trim(p_name),updated_at=now() where id=p_organization_id;
  if not found then raise exception 'ORGANIZATION_NOT_FOUND'; end if;
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.create_identity_store(p_organization_id uuid,p_name text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_code text;
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if length(trim(coalesce(p_name,''))) not between 1 and 120 then raise exception 'INVALID_INPUT'; end if;
  if not public.identity_has_permission(p_organization_id,null,'store.manage') then raise exception 'PERMISSION_DENIED'; end if;
  v_code:='STORE-'||upper(substr(replace(gen_random_uuid()::text,'-',''),1,8));
  insert into public.identity_stores(organization_id,name,code) values(p_organization_id,trim(p_name),v_code);
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.update_identity_store(p_store_id uuid,p_name text,p_status text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_org uuid;
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if p_status not in ('ACTIVE','SUSPENDED','CLOSED') then raise exception 'INVALID_STATUS'; end if;
  if length(trim(coalesce(p_name,''))) not between 1 and 120 then raise exception 'INVALID_INPUT'; end if;
  select organization_id into v_org from public.identity_stores where id=p_store_id;
  if v_org is null then raise exception 'STORE_NOT_FOUND'; end if;
  if not public.identity_has_permission(v_org,null,'store.manage') then raise exception 'PERMISSION_DENIED'; end if;
  update public.identity_stores set name=trim(p_name),status=p_status,updated_at=now() where id=p_store_id;
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.list_identity_invitations(p_organization_id uuid,p_status text default null)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,null,'members.read')
     and not public.identity_has_permission(p_organization_id,null,'members.invite') then raise exception 'PERMISSION_DENIED'; end if;
  if p_status is not null and p_status not in ('PENDING','ACCEPTED','REVOKED','EXPIRED') then raise exception 'INVALID_STATUS'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id',i.id,'organizationId',i.organization_id,'storeId',i.store_id,
      'inviteeAddress',i.invitee_address,'invitedBy',i.invited_by,
      'status',case when i.status='PENDING' and i.expires_at<=now() then 'EXPIRED' else i.status end,
      'createdAt',extract(epoch from i.created_at)*1000,'expiresAt',extract(epoch from i.expires_at)*1000,
      'acceptedAt',case when i.accepted_at is null then null else extract(epoch from i.accepted_at)*1000 end
    ) order by i.created_at desc)
    from public.identity_invitations i where i.organization_id=p_organization_id
      and (p_status is null or (case when i.status='PENDING' and i.expires_at<=now() then 'EXPIRED' else i.status end)=p_status)
  ),'[]'::jsonb);
end;
$$;

create or replace function public.add_identity_employee_to_store(
  p_organization_id uuid,p_store_id uuid,p_account_id uuid,p_role_ids uuid[] default '{}'
) returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_membership uuid;
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,p_store_id,'members.manage') then raise exception 'PERMISSION_DENIED'; end if;
  if not exists(select 1 from public.identity_stores where id=p_store_id and organization_id=p_organization_id and status='ACTIVE') then raise exception 'STORE_NOT_FOUND'; end if;
  if not exists(select 1 from public.identity_profiles where id=p_account_id and status='ACTIVE')
     or not exists(select 1 from public.identity_memberships where account_id=p_account_id and organization_id=p_organization_id and status='ACTIVE') then
    raise exception 'EMPLOYEE_NOT_IN_ORGANIZATION';
  end if;
  if exists(select 1 from unnest(coalesce(p_role_ids,'{}')) requested(role_id)
    where not exists(select 1 from public.identity_roles r where r.id=requested.role_id
      and r.organization_id=p_organization_id and r.active and (r.store_id is null or r.store_id=p_store_id))) then
    raise exception 'INVALID_ROLE';
  end if;
  insert into public.identity_memberships(account_id,organization_id,store_id,status,joined_at)
    values(p_account_id,p_organization_id,p_store_id,'ACTIVE',now()) on conflict do nothing;
  select id into v_membership from public.identity_memberships
    where account_id=p_account_id and organization_id=p_organization_id and store_id=p_store_id;
  if v_membership is null then raise exception 'MEMBERSHIP_CREATE_FAILED'; end if;
  insert into public.identity_membership_roles(membership_id,role_id)
    select v_membership,unnest(coalesce(p_role_ids,'{}')) on conflict do nothing;
  return public.get_identity_snapshot();
end;
$$;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values('avatars','avatars',true,5242880,array['image/jpeg','image/png','image/webp'])
on conflict(id) do update set public=true,file_size_limit=5242880,allowed_mime_types=array['image/jpeg','image/png','image/webp'];

drop policy if exists av_identity_avatar_read_own on storage.objects;
drop policy if exists av_identity_avatar_insert_own on storage.objects;
drop policy if exists av_identity_avatar_update_own on storage.objects;
create policy av_identity_avatar_read_own on storage.objects for select to authenticated
  using(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
create policy av_identity_avatar_insert_own on storage.objects for insert to authenticated
  with check(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
create policy av_identity_avatar_update_own on storage.objects for update to authenticated
  using(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text)
  with check(bucket_id='avatars' and (storage.foldername(name))[1]=(select auth.uid())::text);
grant select,insert,update on storage.objects to authenticated;

revoke all on function public.create_identity_organization(text,text) from public;
revoke all on function public.update_identity_organization(uuid,text) from public;
revoke all on function public.create_identity_store(uuid,text) from public;
revoke all on function public.update_identity_store(uuid,text,text) from public;
revoke all on function public.list_identity_invitations(uuid,text) from public;
revoke all on function public.add_identity_employee_to_store(uuid,uuid,uuid,uuid[]) from public;
grant execute on function public.create_identity_organization(text,text) to authenticated;
grant execute on function public.update_identity_organization(uuid,text) to authenticated;
grant execute on function public.create_identity_store(uuid,text) to authenticated;
grant execute on function public.update_identity_store(uuid,text,text) to authenticated;
grant execute on function public.list_identity_invitations(uuid,text) to authenticated;
grant execute on function public.add_identity_employee_to_store(uuid,uuid,uuid,uuid[]) to authenticated;
revoke all on function public.identity_is_member(uuid) from public;
revoke all on function public.identity_has_permission(uuid,uuid,text) from public;
grant execute on function public.identity_is_member(uuid) to authenticated;
grant execute on function public.identity_has_permission(uuid,uuid,text) to authenticated;
