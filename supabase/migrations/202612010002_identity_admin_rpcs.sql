-- Additional identity administration RPCs and member directory access.
create or replace function public.revoke_identity_invitation(p_invitation_id uuid)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_inv public.identity_invitations;
begin
  select * into v_inv from public.identity_invitations where id=p_invitation_id for update;
  if not found then raise exception 'INVITATION_NOT_FOUND'; end if;
  if v_inv.invited_by <> auth.uid()
    and not public.identity_has_permission(v_inv.organization_id,v_inv.store_id,'members.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if v_inv.status <> 'PENDING' then raise exception 'INVITATION_NOT_PENDING'; end if;
  update public.identity_invitations set status='REVOKED' where id=p_invitation_id;
end;
$$;

create or replace function public.list_identity_employees(p_organization_id uuid,p_store_id uuid default null)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
begin
  if not public.identity_is_member(p_organization_id) then raise exception 'PERMISSION_DENIED'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'account',jsonb_build_object('id',p.id,'displayName',p.display_name,'email',u.email,
        'phone',p.phone,'avatarUrl',p.avatar_url,'status',p.status,
        'createdAt',extract(epoch from p.created_at)*1000,'updatedAt',extract(epoch from p.updated_at)*1000),
      'membership',jsonb_build_object('id',m.id,'accountId',m.account_id,'organizationId',m.organization_id,
        'storeId',m.store_id,'status',m.status,'joinedAt',extract(epoch from m.joined_at)*1000,
        'updatedAt',extract(epoch from m.updated_at)*1000),
      'roles',coalesce((select jsonb_agg(jsonb_build_object('id',r.id,'organizationId',r.organization_id,
        'storeId',r.store_id,'code',r.code,'name',r.name,'active',r.active))
        from public.identity_membership_roles mr join public.identity_roles r on r.id=mr.role_id
        where mr.membership_id=m.id),'[]'::jsonb)
    ))
    from public.identity_memberships m
    join public.identity_profiles p on p.id=m.account_id
    join auth.users u on u.id=p.id
    where m.organization_id=p_organization_id and m.status in ('ACTIVE','INVITED')
      and (p_store_id is null or m.store_id is null or m.store_id=p_store_id)
  ),'[]'::jsonb);
end;
$$;

create or replace function public.update_identity_membership_roles(p_membership_id uuid,p_role_ids uuid[])
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_membership public.identity_memberships;
begin
  select * into v_membership from public.identity_memberships where id=p_membership_id;
  if not found or not public.identity_has_permission(v_membership.organization_id,v_membership.store_id,'roles.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if exists(select 1 from unnest(coalesce(p_role_ids,'{}')) as requested(role_id)
    where not exists(select 1 from public.identity_roles r where r.id=requested.role_id
      and r.organization_id=v_membership.organization_id
      and (r.store_id is null or r.store_id=v_membership.store_id))) then
    raise exception 'INVALID_ROLE';
  end if;
  delete from public.identity_membership_roles where membership_id=p_membership_id;
  insert into public.identity_membership_roles(membership_id,role_id)
    select p_membership_id, unnest(coalesce(p_role_ids,'{}'));
end;
$$;

create or replace function public.set_identity_membership_status(p_membership_id uuid,p_status text)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_membership public.identity_memberships;
begin
  if p_status not in ('ACTIVE','SUSPENDED','LEFT') then raise exception 'INVALID_STATUS'; end if;
  select * into v_membership from public.identity_memberships where id=p_membership_id;
  if not found or not public.identity_has_permission(v_membership.organization_id,v_membership.store_id,'members.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if v_membership.account_id=auth.uid() then raise exception 'CANNOT_CHANGE_SELF'; end if;
  update public.identity_memberships set status=p_status,updated_at=now() where id=p_membership_id;
end;
$$;

drop policy if exists identity_profile_member_read on public.identity_profiles;
create policy identity_profile_member_read on public.identity_profiles for select to authenticated
using (id=auth.uid() or exists (
  select 1 from public.identity_memberships mine
  join public.identity_memberships theirs on theirs.organization_id=mine.organization_id
  where mine.account_id=auth.uid() and mine.status='ACTIVE'
    and theirs.account_id=identity_profiles.id and theirs.status in ('ACTIVE','INVITED')
));

revoke all on function public.revoke_identity_invitation(uuid) from public;
revoke all on function public.list_identity_employees(uuid,uuid) from public;
revoke all on function public.update_identity_membership_roles(uuid,uuid[]) from public;
revoke all on function public.set_identity_membership_status(uuid,text) from public;
grant execute on function public.revoke_identity_invitation(uuid) to authenticated;
grant execute on function public.list_identity_employees(uuid,uuid) to authenticated;
grant execute on function public.update_identity_membership_roles(uuid,uuid[]) to authenticated;
grant execute on function public.set_identity_membership_status(uuid,text) to authenticated;
