-- AVELOR hosted identity foundation. Apply once in Supabase SQL Editor.
create extension if not exists pgcrypto;

create table if not exists public.identity_profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null check (length(trim(display_name)) between 1 and 80),
  avatar_url text,
  phone text,
  status text not null default 'ACTIVE' check (status in ('ACTIVE','SUSPENDED','DELETED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.identity_organizations (
  id uuid primary key default gen_random_uuid(),
  name text not null check (length(trim(name)) between 1 and 120),
  slug text not null unique,
  status text not null default 'ACTIVE' check (status in ('ACTIVE','SUSPENDED','CLOSED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.identity_stores (
  id uuid primary key default gen_random_uuid(),
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  name text not null check (length(trim(name)) between 1 and 120),
  code text not null,
  status text not null default 'ACTIVE' check (status in ('ACTIVE','SUSPENDED','CLOSED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (organization_id, code)
);

create table if not exists public.identity_memberships (
  id uuid primary key default gen_random_uuid(),
  account_id uuid not null references auth.users(id) on delete cascade,
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  status text not null default 'ACTIVE' check (status in ('INVITED','ACTIVE','SUSPENDED','LEFT')),
  joined_at timestamptz,
  updated_at timestamptz not null default now(),
);
create unique index if not exists identity_membership_scope_unique
  on public.identity_memberships(account_id, organization_id, coalesce(store_id, '00000000-0000-0000-0000-000000000000'::uuid));

create table if not exists public.identity_roles (
  id uuid primary key default gen_random_uuid(),
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  code text not null,
  name text not null,
  active boolean not null default true,
  unique (organization_id, code, store_id)
);

create table if not exists public.identity_membership_roles (
  membership_id uuid not null references public.identity_memberships(id) on delete cascade,
  role_id uuid not null references public.identity_roles(id) on delete cascade,
  primary key (membership_id, role_id)
);

create table if not exists public.identity_role_permissions (
  role_id uuid not null references public.identity_roles(id) on delete cascade,
  permission_code text not null,
  primary key (role_id, permission_code)
);

create table if not exists public.identity_invitations (
  id uuid primary key default gen_random_uuid(),
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  invitee_address text not null,
  invited_by uuid not null references auth.users(id),
  token_hash text not null unique,
  role_ids uuid[] not null default '{}',
  status text not null default 'PENDING' check (status in ('PENDING','ACCEPTED','REVOKED','EXPIRED')),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  accepted_at timestamptz,
  check (expires_at > created_at)
);

create or replace function public.identity_is_member(p_org uuid)
returns boolean language sql stable security definer set search_path = public, auth
as $$
  select exists (
    select 1 from public.identity_memberships m
    where m.account_id = auth.uid() and m.organization_id = p_org
      and m.status = 'ACTIVE'
  );
$$;

create or replace function public.identity_has_permission(p_org uuid, p_store uuid, p_permission text)
returns boolean language sql stable security definer set search_path = public, auth
as $$
  select exists (
    select 1
    from public.identity_memberships m
    join public.identity_membership_roles mr on mr.membership_id = m.id
    join public.identity_roles r on r.id = mr.role_id and r.active
    join public.identity_role_permissions rp on rp.role_id = r.id
    where m.account_id = auth.uid()
      and m.organization_id = p_org and m.status = 'ACTIVE'
      and (m.store_id is null or m.store_id = p_store)
      and (r.store_id is null or r.store_id = p_store)
      and rp.permission_code = p_permission
  );
$$;

create or replace function public.initialize_organization(
  p_organization_name text,
  p_administrator_display_name text,
  p_initial_store_name text
) returns jsonb
language plpgsql security definer set search_path = public, auth
as $$
declare
  v_user uuid := auth.uid();
  v_org uuid;
  v_store uuid;
  v_role uuid;
  v_slug text;
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  if length(trim(coalesce(p_organization_name,''))) not between 1 and 120
    or length(trim(coalesce(p_administrator_display_name,''))) not between 1 and 80
    or length(trim(coalesce(p_initial_store_name,''))) not between 1 and 120 then
    raise exception 'INVALID_INPUT';
  end if;

  insert into public.identity_profiles(id, display_name)
  values (v_user, trim(p_administrator_display_name))
  on conflict (id) do update set display_name = excluded.display_name, updated_at = now();

  v_slug := regexp_replace(lower(trim(p_organization_name)), '[^a-z0-9]+', '-', 'g');
  v_slug := trim(both '-' from v_slug) || '-' || substr(encode(gen_random_bytes(6),'hex'),1,8);

  insert into public.identity_organizations(name, slug)
  values (trim(p_organization_name), v_slug) returning id into v_org;
  insert into public.identity_stores(organization_id, name, code)
  values (v_org, trim(p_initial_store_name), 'STORE-001') returning id into v_store;
  insert into public.identity_memberships(account_id, organization_id, store_id, status, joined_at)
  values (v_user, v_org, null, 'ACTIVE', now());
  insert into public.identity_memberships(account_id, organization_id, store_id, status, joined_at)
  values (v_user, v_org, v_store, 'ACTIVE', now());

  insert into public.identity_roles(organization_id, code, name)
  values (v_org, 'OWNER', '所有者') returning id into v_role;
  insert into public.identity_membership_roles(membership_id, role_id)
  select id, v_role from public.identity_memberships
  where account_id = v_user and organization_id = v_org;

  insert into public.identity_role_permissions(role_id, permission_code)
  select v_role, unnest(array[
    'organization.manage','store.manage','members.read','members.invite','members.manage',
    'roles.manage','profile.manage','chat.read','chat.send','inventory.read','inventory.write',
    'kitchen.read','kitchen.write','frontoffice.read','frontoffice.write'
  ]);
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.get_identity_snapshot()
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  return jsonb_build_object(
    'account', (select jsonb_build_object(
      'id', p.id, 'displayName', p.display_name, 'email', u.email, 'phone', p.phone,
      'avatarUrl', p.avatar_url, 'status', p.status,
      'createdAt', extract(epoch from p.created_at)*1000,
      'updatedAt', extract(epoch from p.updated_at)*1000
    ) from public.identity_profiles p join auth.users u on u.id=p.id where p.id=v_user),
    'organizations', coalesce((select jsonb_agg(jsonb_build_object(
      'id',o.id,'name',o.name,'slug',o.slug,'status',o.status,
      'createdAt',extract(epoch from o.created_at)*1000,'updatedAt',extract(epoch from o.updated_at)*1000
    )) from public.identity_organizations o join public.identity_memberships m on m.organization_id=o.id
      where m.account_id=v_user and m.status='ACTIVE'), '[]'::jsonb),
    'stores', coalesce((select jsonb_agg(jsonb_build_object(
      'id',s.id,'organizationId',s.organization_id,'name',s.name,'code',s.code,'status',s.status,
      'createdAt',extract(epoch from s.created_at)*1000,'updatedAt',extract(epoch from s.updated_at)*1000
    )) from public.identity_stores s join public.identity_memberships m on m.organization_id=s.organization_id
      where m.account_id=v_user and m.status='ACTIVE'), '[]'::jsonb),
    'memberships', coalesce((select jsonb_agg(jsonb_build_object(
      'id',m.id,'accountId',m.account_id,'organizationId',m.organization_id,'storeId',m.store_id,
      'status',m.status,'joinedAt',extract(epoch from m.joined_at)*1000,
      'updatedAt',extract(epoch from m.updated_at)*1000
    )) from public.identity_memberships m where m.account_id=v_user), '[]'::jsonb),
    'roles', coalesce((select jsonb_agg(jsonb_build_object(
      'id',r.id,'organizationId',r.organization_id,'storeId',r.store_id,
      'code',r.code,'name',r.name,'active',r.active
    )) from public.identity_roles r join public.identity_membership_roles mr on mr.role_id=r.id
      join public.identity_memberships m on m.id=mr.membership_id where m.account_id=v_user), '[]'::jsonb),
    'membershipRoles', coalesce((select jsonb_agg(jsonb_build_object(
      'membershipId',mr.membership_id,'roleId',mr.role_id
    )) from public.identity_membership_roles mr join public.identity_memberships m on m.id=mr.membership_id
      where m.account_id=v_user), '[]'::jsonb),
    'permissionGrants', coalesce((select jsonb_agg(jsonb_build_object(
      'roleId',rp.role_id,'permissionCode',rp.permission_code
    )) from public.identity_role_permissions rp join public.identity_membership_roles mr on mr.role_id=rp.role_id
      join public.identity_memberships m on m.id=mr.membership_id where m.account_id=v_user), '[]'::jsonb),
    'invitations', coalesce((select jsonb_agg(jsonb_build_object(
      'id',i.id,'organizationId',i.organization_id,'storeId',i.store_id,
      'inviteeAddress',i.invitee_address,'invitedBy',i.invited_by,'status',i.status,
      'createdAt',extract(epoch from i.created_at)*1000,'expiresAt',extract(epoch from i.expires_at)*1000,
      'acceptedAt',extract(epoch from i.accepted_at)*1000
    )) from public.identity_invitations i where i.invited_by=v_user), '[]'::jsonb),
    'session', jsonb_build_object(
      'accountId',v_user,
      'organizationId',(select organization_id from public.identity_memberships where account_id=v_user and status='ACTIVE' order by joined_at limit 1),
      'storeId',(select store_id from public.identity_memberships where account_id=v_user and status='ACTIVE' and store_id is not null order by joined_at limit 1),
      'serverSessionId',coalesce(auth.jwt()->>'session_id',v_user::text),
      'issuedAt',extract(epoch from now())*1000,
      'lastVerifiedAt',extract(epoch from now())*1000,
      'leaseExpiresAt',extract(epoch from now()+interval '24 hours')*1000
    )
  );
end;
$$;

create or replace function public.create_identity_invitation(
  p_organization_id uuid, p_store_id uuid, p_invitee_address text,
  p_role_ids uuid[], p_expires_at timestamptz
) returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_token text := encode(gen_random_bytes(32),'hex'); v_row public.identity_invitations;
begin
  if auth.uid() is null or not public.identity_has_permission(p_organization_id,p_store_id,'members.invite') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if p_expires_at <= now() or p_expires_at > now()+interval '30 days' then raise exception 'INVALID_EXPIRY'; end if;
  if exists(select 1 from unnest(coalesce(p_role_ids,'{}')) x
    where not exists(select 1 from public.identity_roles r where r.id=x and r.organization_id=p_organization_id)) then
    raise exception 'INVALID_ROLE';
  end if;
  insert into public.identity_invitations(organization_id,store_id,invitee_address,invited_by,token_hash,role_ids,expires_at)
  values(p_organization_id,p_store_id,lower(trim(p_invitee_address)),auth.uid(),encode(digest(v_token,'sha256'),'hex'),coalesce(p_role_ids,'{}'),p_expires_at)
  returning * into v_row;
  return jsonb_build_object('id',v_row.id,'organizationId',v_row.organization_id,'storeId',v_row.store_id,
    'inviteeAddress',v_row.invitee_address,'invitedBy',v_row.invited_by,'status',v_row.status,
    'createdAt',extract(epoch from v_row.created_at)*1000,'expiresAt',extract(epoch from v_row.expires_at)*1000,
    'invitationToken',v_token);
end;
$$;

create or replace function public.accept_identity_invitation(p_token text, p_display_name text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid(); v_inv public.identity_invitations;
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  select * into v_inv from public.identity_invitations
    where token_hash=encode(digest(p_token,'sha256'),'hex') for update;
  if not found or v_inv.status <> 'PENDING' or v_inv.expires_at <= now() then raise exception 'INVITATION_INVALID'; end if;
  if lower(v_inv.invitee_address) <> lower(coalesce(auth.jwt()->>'email','')) then raise exception 'INVITATION_EMAIL_MISMATCH'; end if;
  insert into public.identity_profiles(id,display_name) values(v_user,trim(p_display_name))
    on conflict(id) do update set display_name=excluded.display_name,updated_at=now();
  insert into public.identity_memberships(account_id,organization_id,store_id,status,joined_at)
    values(v_user,v_inv.organization_id,v_inv.store_id,'ACTIVE',now())
    on conflict do nothing;
  insert into public.identity_membership_roles(membership_id,role_id)
    select m.id, unnest(v_inv.role_ids) from public.identity_memberships m
    where m.account_id=v_user and m.organization_id=v_inv.organization_id
      and m.store_id is not distinct from v_inv.store_id
    on conflict do nothing;
  update public.identity_invitations set status='ACCEPTED',accepted_at=now() where id=v_inv.id;
  return public.get_identity_snapshot();
end;
$$;

create or replace function public.update_identity_profile(p_display_name text,p_avatar_url text)
returns jsonb language plpgsql security definer set search_path = public, auth
as $$
begin
  if auth.uid() is null then raise exception 'AUTH_REQUIRED'; end if;
  if length(trim(coalesce(p_display_name,''))) not between 1 and 80 then raise exception 'INVALID_DISPLAY_NAME'; end if;
  update public.identity_profiles set display_name=trim(p_display_name),avatar_url=nullif(trim(p_avatar_url),''),updated_at=now()
    where id=auth.uid();
  return public.get_identity_snapshot();
end;
$$;

alter table public.identity_profiles enable row level security;
alter table public.identity_organizations enable row level security;
alter table public.identity_stores enable row level security;
alter table public.identity_memberships enable row level security;
alter table public.identity_roles enable row level security;
alter table public.identity_membership_roles enable row level security;
alter table public.identity_role_permissions enable row level security;
alter table public.identity_invitations enable row level security;

create policy identity_profile_self_read on public.identity_profiles for select to authenticated using (id=auth.uid());
create policy identity_profile_self_update on public.identity_profiles for update to authenticated using (id=auth.uid()) with check (id=auth.uid());
create policy identity_org_member_read on public.identity_organizations for select to authenticated using (public.identity_is_member(id));
create policy identity_store_member_read on public.identity_stores for select to authenticated using (public.identity_is_member(organization_id));
create policy identity_membership_scope_read on public.identity_memberships for select to authenticated using (account_id=auth.uid() or public.identity_is_member(organization_id));
create policy identity_role_member_read on public.identity_roles for select to authenticated using (public.identity_is_member(organization_id));
create policy identity_membership_role_read on public.identity_membership_roles for select to authenticated using (
  exists(select 1 from public.identity_memberships m where m.id=membership_id and (m.account_id=auth.uid() or public.identity_is_member(m.organization_id)))
);
create policy identity_role_permission_read on public.identity_role_permissions for select to authenticated using (
  exists(select 1 from public.identity_roles r where r.id=role_id and public.identity_is_member(r.organization_id))
);
create policy identity_invitation_manager_read on public.identity_invitations for select to authenticated using (
  invited_by=auth.uid() or public.identity_has_permission(organization_id,store_id,'members.invite')
);

revoke all on function public.initialize_organization(text,text,text) from public;
revoke all on function public.get_identity_snapshot() from public;
revoke all on function public.create_identity_invitation(uuid,uuid,text,uuid[],timestamptz) from public;
revoke all on function public.accept_identity_invitation(text,text) from public;
revoke all on function public.update_identity_profile(text,text) from public;
grant execute on function public.initialize_organization(text,text,text) to authenticated;
grant execute on function public.get_identity_snapshot() to authenticated;
grant execute on function public.create_identity_invitation(uuid,uuid,text,uuid[],timestamptz) to authenticated;
grant execute on function public.accept_identity_invitation(text,text) to authenticated;
grant execute on function public.update_identity_profile(text,text) to authenticated;
