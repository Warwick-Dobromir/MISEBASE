-- AVELOR work center: organization-scoped notifications and actionable tasks.
-- All access is mediated by authenticated RPCs; direct table access is revoked.

create table if not exists public.work_notifications (
  id uuid primary key default gen_random_uuid(),
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  recipient_account_id uuid references auth.users(id) on delete cascade,
  category text not null default 'ANNOUNCEMENT'
    check (category in ('ANNOUNCEMENT','ORGANIZATION','TASK','SYSTEM')),
  title text not null check (length(trim(title)) between 1 and 120),
  body text not null default '' check (length(body) <= 10000),
  created_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists work_notifications_scope_created_idx
  on public.work_notifications(organization_id, store_id, created_at desc);
create index if not exists work_notifications_recipient_created_idx
  on public.work_notifications(recipient_account_id, created_at desc);

create table if not exists public.work_notification_reads (
  notification_id uuid not null references public.work_notifications(id) on delete cascade,
  account_id uuid not null references auth.users(id) on delete cascade,
  read_at timestamptz not null default now(),
  primary key(notification_id, account_id)
);

create table if not exists public.work_tasks (
  id uuid primary key default gen_random_uuid(),
  organization_id uuid not null references public.identity_organizations(id) on delete cascade,
  store_id uuid references public.identity_stores(id) on delete cascade,
  assignee_account_id uuid not null references auth.users(id) on delete cascade,
  created_by uuid not null references auth.users(id),
  category text not null default 'GENERAL'
    check (category in ('GENERAL','PROFILE_CONFIRMATION','PERMISSION_REQUEST','ROLE_CHANGE','MEMBERSHIP_CHANGE','OTHER')),
  title text not null check (length(trim(title)) between 1 and 120),
  description text not null default '' check (length(description) <= 10000),
  status text not null default 'OPEN'
    check (status in ('OPEN','SUBMITTED','APPROVED','REJECTED','CANCELLED')),
  due_at timestamptz,
  resolution_note text,
  created_at timestamptz not null default now(),
  resolved_at timestamptz
);
create index if not exists work_tasks_assignee_status_idx
  on public.work_tasks(assignee_account_id, status, created_at desc);
create index if not exists work_tasks_creator_status_idx
  on public.work_tasks(created_by, status, created_at desc);

alter table public.work_notifications enable row level security;
alter table public.work_notification_reads enable row level security;
alter table public.work_tasks enable row level security;
revoke all on table public.work_notifications, public.work_notification_reads, public.work_tasks from anon, authenticated;

create or replace function public.list_work_notifications(p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', n.id, 'organizationId', n.organization_id, 'storeId', n.store_id,
      'category', n.category, 'title', n.title, 'body', n.body,
      'senderName', coalesce(sender.display_name, 'AVELOR'),
      'createdAt', extract(epoch from n.created_at) * 1000,
      'readAt', case when r.read_at is null then null else extract(epoch from r.read_at) * 1000 end
    ) order by n.created_at desc)
    from (
      select * from public.work_notifications
      order by created_at desc
      limit greatest(1, least(coalesce(p_limit,100),200))
    ) n
    join public.identity_memberships m
      on m.account_id = v_user and m.organization_id = n.organization_id
      and m.status = 'ACTIVE'
      and (m.store_id is null or n.store_id is null or m.store_id = n.store_id)
    left join public.work_notification_reads r
      on r.notification_id = n.id and r.account_id = v_user
    left join public.identity_profiles sender on sender.id = n.created_by
    where n.recipient_account_id is null or n.recipient_account_id = v_user
  ), '[]'::jsonb);
end;
$$;

create or replace function public.mark_work_notification_read(p_notification_id uuid)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  if not exists (
    select 1 from public.work_notifications n
    join public.identity_memberships m on m.organization_id=n.organization_id
      and m.account_id=v_user and m.status='ACTIVE'
      and (m.store_id is null or n.store_id is null or m.store_id=n.store_id)
    where n.id=p_notification_id
      and (n.recipient_account_id is null or n.recipient_account_id=v_user)
  ) then raise exception 'NOTIFICATION_NOT_FOUND'; end if;
  insert into public.work_notification_reads(notification_id, account_id)
  values (p_notification_id, v_user)
  on conflict (notification_id, account_id) do update set read_at=now();
end;
$$;

create or replace function public.create_work_notification(
  p_organization_id uuid,
  p_store_id uuid,
  p_recipient_account_id uuid,
  p_category text,
  p_title text,
  p_body text
) returns uuid language plpgsql security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid(); v_id uuid;
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,p_store_id,'members.manage')
    and not public.identity_has_permission(p_organization_id,p_store_id,'organization.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if p_category not in ('ANNOUNCEMENT','ORGANIZATION','SYSTEM') then raise exception 'INVALID_CATEGORY'; end if;
  if length(trim(coalesce(p_title,''))) not between 1 and 120 or length(coalesce(p_body,'')) > 10000 then
    raise exception 'INVALID_INPUT';
  end if;
  if p_store_id is not null and not exists (
    select 1 from public.identity_stores s where s.id=p_store_id and s.organization_id=p_organization_id
  ) then raise exception 'INVALID_STORE'; end if;
  if p_recipient_account_id is not null and not exists (
    select 1 from public.identity_memberships m
    where m.account_id=p_recipient_account_id and m.organization_id=p_organization_id
      and m.status='ACTIVE' and (p_store_id is null or m.store_id is null or m.store_id=p_store_id)
  ) then raise exception 'RECIPIENT_NOT_MEMBER'; end if;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (p_organization_id,p_store_id,p_recipient_account_id,p_category,trim(p_title),coalesce(p_body,''),v_user)
  returning id into v_id;
  return v_id;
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
      'id', t.id, 'organizationId', t.organization_id, 'storeId', t.store_id,
      'assigneeId', t.assignee_account_id, 'assigneeName', coalesce(a.display_name,'员工'),
      'creatorId', t.created_by, 'creatorName', coalesce(c.display_name,'员工'),
      'category', t.category, 'title', t.title, 'description', t.description,
      'status', t.status, 'createdAt', extract(epoch from t.created_at)*1000,
      'dueAt', case when t.due_at is null then null else extract(epoch from t.due_at)*1000 end,
      'resolvedAt', case when t.resolved_at is null then null else extract(epoch from t.resolved_at)*1000 end,
      'resolutionNote', t.resolution_note
    ) order by t.created_at desc)
    from (
      select * from public.work_tasks
      where assignee_account_id=v_user or created_by=v_user
      order by created_at desc
      limit greatest(1, least(coalesce(p_limit,100),200))
    ) t
    join public.identity_memberships m on m.account_id=v_user
      and m.organization_id=t.organization_id and m.status='ACTIVE'
      and (m.store_id is null or t.store_id is null or m.store_id=t.store_id)
    left join public.identity_profiles a on a.id=t.assignee_account_id
    left join public.identity_profiles c on c.id=t.created_by
  ), '[]'::jsonb);
end;
$$;

create or replace function public.create_work_task(
  p_organization_id uuid,
  p_store_id uuid,
  p_assignee_account_id uuid,
  p_category text,
  p_title text,
  p_description text,
  p_due_at timestamptz default null
) returns uuid language plpgsql security definer set search_path = public, auth
as $$
declare v_user uuid := auth.uid(); v_id uuid;
begin
  if v_user is null then raise exception 'AUTH_REQUIRED'; end if;
  if not public.identity_has_permission(p_organization_id,p_store_id,'members.manage')
    and not public.identity_has_permission(p_organization_id,p_store_id,'organization.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if p_category not in ('GENERAL','PROFILE_CONFIRMATION','PERMISSION_REQUEST','ROLE_CHANGE','MEMBERSHIP_CHANGE','OTHER') then
    raise exception 'INVALID_CATEGORY';
  end if;
  if length(trim(coalesce(p_title,''))) not between 1 and 120 or length(coalesce(p_description,'')) > 10000 then
    raise exception 'INVALID_INPUT';
  end if;
  if p_assignee_account_id=v_user then raise exception 'CANNOT_ASSIGN_SELF'; end if;
  if not exists (
    select 1 from public.identity_memberships m
    where m.account_id=p_assignee_account_id and m.organization_id=p_organization_id
      and m.status='ACTIVE' and (p_store_id is null or m.store_id is null or m.store_id=p_store_id)
  ) then raise exception 'ASSIGNEE_NOT_MEMBER'; end if;
  insert into public.work_tasks(organization_id,store_id,assignee_account_id,created_by,category,title,description,due_at)
  values (p_organization_id,p_store_id,p_assignee_account_id,v_user,p_category,trim(p_title),coalesce(p_description,''),p_due_at)
  returning id into v_id;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (p_organization_id,p_store_id,p_assignee_account_id,'TASK','收到一项待处理事项',trim(p_title),v_user);
  return v_id;
end;
$$;

create or replace function public.submit_work_task(p_task_id uuid,p_note text default null)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_task public.work_tasks;
begin
  select * into v_task from public.work_tasks where id=p_task_id for update;
  if not found or v_task.assignee_account_id<>auth.uid() then raise exception 'TASK_NOT_FOUND'; end if;
  if v_task.status not in ('OPEN','REJECTED') then raise exception 'TASK_NOT_OPEN'; end if;
  update public.work_tasks set status='SUBMITTED',resolution_note=nullif(trim(coalesce(p_note,'')),''),resolved_at=now()
    where id=p_task_id;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (v_task.organization_id,v_task.store_id,v_task.created_by,'TASK','事项已提交',v_task.title,auth.uid());
end;
$$;

create or replace function public.review_work_task(p_task_id uuid,p_approve boolean,p_note text default null)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_task public.work_tasks;
begin
  select * into v_task from public.work_tasks where id=p_task_id for update;
  if not found then raise exception 'TASK_NOT_FOUND'; end if;
  if v_task.created_by<>auth.uid()
    and not public.identity_has_permission(v_task.organization_id,v_task.store_id,'members.manage') then
    raise exception 'PERMISSION_DENIED';
  end if;
  if v_task.status<>'SUBMITTED' then raise exception 'TASK_NOT_SUBMITTED'; end if;
  update public.work_tasks set status=case when p_approve then 'APPROVED' else 'REJECTED' end,
    resolution_note=nullif(trim(coalesce(p_note,'')),''),resolved_at=now()
    where id=p_task_id;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (v_task.organization_id,v_task.store_id,v_task.assignee_account_id,'TASK',
    case when p_approve then '事项已通过' else '事项需要修改' end,
    v_task.title || case when coalesce(trim(p_note),'')='' then '' else E'\n' || trim(p_note) end,auth.uid());
end;
$$;

create or replace function public.cancel_work_task(p_task_id uuid)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_task public.work_tasks;
begin
  select * into v_task from public.work_tasks where id=p_task_id for update;
  if not found or v_task.created_by<>auth.uid() then raise exception 'TASK_NOT_FOUND'; end if;
  if v_task.status not in ('OPEN','SUBMITTED','REJECTED') then raise exception 'TASK_CANNOT_CANCEL'; end if;
  update public.work_tasks set status='CANCELLED',resolved_at=now() where id=p_task_id;
end;
$$;

-- Membership lifecycle events feed the same notification center.
create or replace function public.notify_identity_membership_change()
returns trigger language plpgsql security definer set search_path = public, auth
as $$
declare v_org_name text; v_store_name text;
begin
  if tg_op='UPDATE' and new.status is distinct from old.status then
    select name into v_org_name from public.identity_organizations where id=new.organization_id;
    select name into v_store_name from public.identity_stores where id=new.store_id;
    insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
    values (new.organization_id,new.store_id,new.account_id,'ORGANIZATION','工作关系发生变更',
      coalesce(v_org_name,'组织') || case when v_store_name is null then '' else ' / ' || v_store_name end
      || '：成员状态更新为 ' || new.status,auth.uid());
  end if;
  return new;
end;
$$;
drop trigger if exists identity_membership_work_notification on public.identity_memberships;
create trigger identity_membership_work_notification
after update of status on public.identity_memberships
for each row execute function public.notify_identity_membership_change();

-- Restrict every callable function to signed-in users; internal tables remain inaccessible via REST.
revoke all on function public.list_work_notifications(integer) from public, anon;
revoke all on function public.mark_work_notification_read(uuid) from public, anon;
revoke all on function public.create_work_notification(uuid,uuid,uuid,text,text,text) from public, anon;
revoke all on function public.list_work_tasks(integer) from public, anon;
revoke all on function public.create_work_task(uuid,uuid,uuid,text,text,text,timestamptz) from public, anon;
revoke all on function public.submit_work_task(uuid,text) from public, anon;
revoke all on function public.review_work_task(uuid,boolean,text) from public, anon;
revoke all on function public.cancel_work_task(uuid) from public, anon;
grant execute on function public.list_work_notifications(integer) to authenticated;
grant execute on function public.mark_work_notification_read(uuid) to authenticated;
grant execute on function public.create_work_notification(uuid,uuid,uuid,text,text,text) to authenticated;
grant execute on function public.list_work_tasks(integer) to authenticated;
grant execute on function public.create_work_task(uuid,uuid,uuid,text,text,text,timestamptz) to authenticated;
grant execute on function public.submit_work_task(uuid,text) to authenticated;
grant execute on function public.review_work_task(uuid,boolean,text) to authenticated;
grant execute on function public.cancel_work_task(uuid) to authenticated;

notify pgrst, 'reload schema';
