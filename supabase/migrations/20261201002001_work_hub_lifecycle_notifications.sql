-- Deduplicate workspace-scoped inbox queries and emit identity lifecycle notifications.
create or replace function public.list_work_notifications(p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', q.id, 'organizationId', q.organization_id, 'storeId', q.store_id,
      'category', q.category, 'title', q.title, 'body', q.body,
      'senderName', coalesce(q.sender_name, 'AVELOR'),
      'createdAt', extract(epoch from q.created_at) * 1000,
      'readAt', case when q.read_at is null then null else extract(epoch from q.read_at) * 1000 end
    ) order by q.created_at desc)
    from (
      select n.id,n.organization_id,n.store_id,n.category,n.title,n.body,n.created_at,
        sender.display_name as sender_name,r.read_at
      from public.work_notifications n
      left join public.work_notification_reads r
        on r.notification_id=n.id and r.account_id=v_user
      left join public.identity_profiles sender on sender.id=n.created_by
      where (n.recipient_account_id is null or n.recipient_account_id=v_user)
        and exists (
          select 1 from public.identity_memberships m
          where m.account_id=v_user and m.organization_id=n.organization_id and m.status='ACTIVE'
            and (m.store_id is null or n.store_id is null or m.store_id=n.store_id)
        )
      order by n.created_at desc
      limit greatest(1, least(coalesce(p_limit,100),200))
    ) q
  ), '[]'::jsonb);
end;
$$;

create or replace function public.list_work_tasks(p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', q.id, 'organizationId', q.organization_id, 'storeId', q.store_id,
      'assigneeId', q.assignee_account_id, 'assigneeName', coalesce(q.assignee_name,'员工'),
      'creatorId', q.created_by, 'creatorName', coalesce(q.creator_name,'员工'),
      'category', q.category, 'title', q.title, 'description', q.description,
      'status', q.status, 'createdAt', extract(epoch from q.created_at)*1000,
      'dueAt', case when q.due_at is null then null else extract(epoch from q.due_at)*1000 end,
      'resolvedAt', case when q.resolved_at is null then null else extract(epoch from q.resolved_at)*1000 end,
      'resolutionNote', q.resolution_note
    ) order by q.created_at desc)
    from (
      select t.*, a.display_name as assignee_name, c.display_name as creator_name
      from public.work_tasks t
      left join public.identity_profiles a on a.id=t.assignee_account_id
      left join public.identity_profiles c on c.id=t.created_by
      where (t.assignee_account_id=v_user or t.created_by=v_user)
        and exists (
          select 1 from public.identity_memberships m
          where m.account_id=v_user and m.organization_id=t.organization_id and m.status='ACTIVE'
            and (m.store_id is null or t.store_id is null or m.store_id=t.store_id)
        )
      order by t.created_at desc
      limit greatest(1, least(coalesce(p_limit,100),200))
    ) q
  ), '[]'::jsonb);
end;
$$;

create or replace function public.notify_identity_invitation_created()
returns trigger language plpgsql security definer set search_path = public, auth
as $$
declare v_recipient uuid; v_org text; v_store text;
begin
  select id into v_recipient from auth.users where lower(email)=lower(new.invitee_address) limit 1;
  if v_recipient is not null then
    select name into v_org from public.identity_organizations where id=new.organization_id;
    select name into v_store from public.identity_stores where id=new.store_id;
    insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
    values (new.organization_id,new.store_id,v_recipient,'ORGANIZATION','收到组织邀请',
      coalesce(v_org,'组织') || case when v_store is null then '' else ' / ' || v_store end
      || ' 已向你的登录邮箱发起邀请。请联系邀请人获取邀请链接并完成加入。',new.invited_by);
  end if;
  return new;
end;
$$;
drop trigger if exists identity_invitation_work_notification on public.identity_invitations;
create trigger identity_invitation_work_notification
after insert on public.identity_invitations
for each row execute function public.notify_identity_invitation_created();

create or replace function public.notify_identity_role_assignment()
returns trigger language plpgsql security definer set search_path = public, auth
as $$
declare v_membership public.identity_memberships; v_role_name text; v_mid uuid; v_rid uuid;
begin
  if tg_op='DELETE' then v_mid:=old.membership_id; v_rid:=old.role_id;
  else v_mid:=new.membership_id; v_rid:=new.role_id; end if;
  select * into v_membership from public.identity_memberships where id=v_mid;
  if not found then\n    if tg_op='DELETE' then return old; else return new; end if;\n  end if;
  select name into v_role_name from public.identity_roles where id=v_rid;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (v_membership.organization_id,v_membership.store_id,v_membership.account_id,'ORGANIZATION','岗位分配发生变更',
    '岗位：' || coalesce(v_role_name,'未命名岗位') || case when tg_op='DELETE' then '（已移除）' else '（已分配）' end,
    auth.uid());
  if tg_op='DELETE' then return old; else return new; end if;
end;
$$;
drop trigger if exists identity_membership_role_work_notification on public.identity_membership_roles;
create trigger identity_membership_role_work_notification
after insert or delete on public.identity_membership_roles
for each row execute function public.notify_identity_role_assignment();

create or replace function public.cancel_work_task(p_task_id uuid)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_task public.work_tasks;
begin
  select * into v_task from public.work_tasks where id=p_task_id for update;
  if not found or v_task.created_by<>auth.uid() then raise exception 'TASK_NOT_FOUND'; end if;
  if v_task.status not in ('OPEN','SUBMITTED','REJECTED') then raise exception 'TASK_CANNOT_CANCEL'; end if;
  update public.work_tasks set status='CANCELLED',resolved_at=now() where id=p_task_id;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (v_task.organization_id,v_task.store_id,v_task.assignee_account_id,'TASK','事项已撤回',v_task.title,auth.uid());
end;
$$;

-- Trigger helpers must never be callable as public RPC endpoints.
revoke all on function public.notify_identity_membership_change() from public, anon, authenticated;
revoke all on function public.notify_identity_invitation_created() from public, anon, authenticated;
revoke all on function public.notify_identity_role_assignment() from public, anon, authenticated;
notify pgrst, 'reload schema';
