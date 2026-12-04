-- Revalidate active membership for every task mutation, not only at creation time.
create or replace function public.submit_work_task(p_task_id uuid,p_note text default null)
returns void language plpgsql security definer set search_path = public, auth
as $$
declare v_task public.work_tasks;
begin
  select * into v_task from public.work_tasks where id=p_task_id for update;
  if not found or v_task.assignee_account_id<>auth.uid() then raise exception 'TASK_NOT_FOUND'; end if;
  if not exists (
    select 1 from public.identity_memberships m
    where m.account_id=auth.uid() and m.organization_id=v_task.organization_id and m.status='ACTIVE'
      and (m.store_id is null or v_task.store_id is null or m.store_id=v_task.store_id)
  ) then raise exception 'PERMISSION_DENIED'; end if;
  if v_task.status not in ('OPEN','REJECTED') then raise exception 'TASK_NOT_OPEN'; end if;
  update public.work_tasks set status='SUBMITTED',
    resolution_note=nullif(trim(coalesce(p_note,'')),''),resolved_at=now()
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
  if not exists (
    select 1 from public.identity_memberships m
    where m.account_id=auth.uid() and m.organization_id=v_task.organization_id and m.status='ACTIVE'
      and (m.store_id is null or v_task.store_id is null or m.store_id=v_task.store_id)
  ) then raise exception 'PERMISSION_DENIED'; end if;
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
  if not exists (
    select 1 from public.identity_memberships m
    where m.account_id=auth.uid() and m.organization_id=v_task.organization_id and m.status='ACTIVE'
      and (m.store_id is null or v_task.store_id is null or m.store_id=v_task.store_id)
  ) then raise exception 'PERMISSION_DENIED'; end if;
  if v_task.status not in ('OPEN','SUBMITTED','REJECTED') then raise exception 'TASK_CANNOT_CANCEL'; end if;
  update public.work_tasks set status='CANCELLED',resolved_at=now() where id=p_task_id;
  insert into public.work_notifications(organization_id,store_id,recipient_account_id,category,title,body,created_by)
  values (v_task.organization_id,v_task.store_id,v_task.assignee_account_id,'TASK','事项已撤回',v_task.title,auth.uid());
end;
$$;

revoke all on function public.submit_work_task(uuid,text) from public, anon;
revoke all on function public.review_work_task(uuid,boolean,text) from public, anon;
revoke all on function public.cancel_work_task(uuid) from public, anon;
grant execute on function public.submit_work_task(uuid,text) to authenticated;
grant execute on function public.review_work_task(uuid,boolean,text) to authenticated;
grant execute on function public.cancel_work_task(uuid) to authenticated;
notify pgrst, 'reload schema';
