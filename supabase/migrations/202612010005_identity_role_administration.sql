-- Role administration API. OWNER remains immutable; organization/store roles are configurable.
create unique index if not exists identity_roles_scope_code_unique
  on public.identity_roles(organization_id,code,coalesce(store_id,'00000000-0000-0000-0000-000000000000'::uuid));

create or replace function public.list_identity_roles(p_organization_id uuid,p_store_id uuid default null)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,p_store_id,'roles.manage') then raise exception 'PERMISSION_DENIED'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id',r.id,'organizationId',r.organization_id,'storeId',r.store_id,
      'code',r.code,'name',r.name,'active',r.active,
      'permissionCodes',coalesce((select jsonb_agg(rp.permission_code order by rp.permission_code)
        from public.identity_role_permissions rp where rp.role_id=r.id),'[]'::jsonb)
    ) order by r.store_id nulls first,r.name)
    from public.identity_roles r
    where r.organization_id=p_organization_id and (p_store_id is null or r.store_id is null or r.store_id=p_store_id)
  ),'[]'::jsonb);
end;
$$;

create or replace function public.create_identity_role(
  p_organization_id uuid,p_store_id uuid,p_code text,p_name text,p_permission_codes text[] default '{}'
) returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_role public.identity_roles;
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,p_store_id,'roles.manage') then raise exception 'PERMISSION_DENIED'; end if;
  if p_store_id is not null and not exists(select 1 from public.identity_stores
    where id=p_store_id and organization_id=p_organization_id and status='ACTIVE') then raise exception 'STORE_NOT_FOUND'; end if;
  if coalesce(p_code,'') !~ '^[A-Z][A-Z0-9_]{1,39}$' or upper(trim(coalesce(p_name,'')))='' or length(trim(p_name))>80 then
    raise exception 'INVALID_ROLE';
  end if;
  if p_code='OWNER' then raise exception 'BUILTIN_ROLE_IMMUTABLE'; end if;
  if exists(select 1 from unnest(coalesce(p_permission_codes,'{}')) x
    where x not in ('organization.manage','store.manage','members.read','members.invite','members.manage',
      'roles.manage','profile.manage','chat.read','chat.send','inventory.read','inventory.write',
      'kitchen.read','kitchen.write','frontoffice.read','frontoffice.write')) then raise exception 'INVALID_PERMISSION'; end if;
  insert into public.identity_roles(organization_id,store_id,code,name)
    values(p_organization_id,p_store_id,p_code,trim(p_name)) returning * into v_role;
  insert into public.identity_role_permissions(role_id,permission_code)
    select v_role.id,unnest(coalesce(p_permission_codes,'{}'));
  return jsonb_build_object(
    'id',v_role.id,'organizationId',v_role.organization_id,'storeId',v_role.store_id,
    'code',v_role.code,'name',v_role.name,'active',v_role.active,
    'permissionCodes',coalesce((select jsonb_agg(permission_code order by permission_code)
      from public.identity_role_permissions where role_id=v_role.id),'[]'::jsonb)
  );
end;
$$;

create or replace function public.update_identity_role_permissions(p_role_id uuid,p_permission_codes text[])
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_role public.identity_roles;
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  select * into v_role from public.identity_roles where id=p_role_id;
  if not found then raise exception 'ROLE_NOT_FOUND'; end if;
  if v_role.code='OWNER' then raise exception 'BUILTIN_ROLE_IMMUTABLE'; end if;
  if not public.identity_has_permission(v_role.organization_id,v_role.store_id,'roles.manage') then raise exception 'PERMISSION_DENIED'; end if;
  if exists(select 1 from unnest(coalesce(p_permission_codes,'{}')) x
    where x not in ('organization.manage','store.manage','members.read','members.invite','members.manage',
      'roles.manage','profile.manage','chat.read','chat.send','inventory.read','inventory.write',
      'kitchen.read','kitchen.write','frontoffice.read','frontoffice.write')) then raise exception 'INVALID_PERMISSION'; end if;
  delete from public.identity_role_permissions where role_id=p_role_id;
  insert into public.identity_role_permissions(role_id,permission_code)
    select p_role_id,unnest(coalesce(p_permission_codes,'{}'));
end;
$$;

revoke all on function public.list_identity_roles(uuid,uuid) from public;
revoke all on function public.create_identity_role(uuid,uuid,text,text,text[]) from public;
revoke all on function public.update_identity_role_permissions(uuid,text[]) from public;
grant execute on function public.list_identity_roles(uuid,uuid) to authenticated;
grant execute on function public.create_identity_role(uuid,uuid,text,text,text[]) to authenticated;
grant execute on function public.update_identity_role_permissions(uuid,text[]) to authenticated;
