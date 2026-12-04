-- Restrict identity writes to SECURITY DEFINER RPCs; clients never receive table write grants.
drop policy if exists identity_profile_self_update on public.identity_profiles;

revoke insert, update, delete, truncate, references, trigger
  on public.identity_profiles, public.identity_organizations, public.identity_stores,
     public.identity_memberships, public.identity_roles, public.identity_membership_roles,
     public.identity_role_permissions, public.identity_invitations
  from anon, authenticated;

grant select on public.identity_profiles, public.identity_organizations, public.identity_stores,
  public.identity_memberships, public.identity_roles, public.identity_membership_roles,
  public.identity_role_permissions, public.identity_invitations to authenticated;

revoke all on function public.identity_is_member(uuid) from public;
revoke all on function public.identity_has_permission(uuid,uuid,text) from public;
grant execute on function public.identity_is_member(uuid) to authenticated;
grant execute on function public.identity_has_permission(uuid,uuid,text) to authenticated;
