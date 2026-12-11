-- ============================================================
-- TAMARA — staff_set_feature: تغيير مفتاح واحد جوه settings.features
-- (كان البورد بينادي الدالة دي وهي مش موجودة، فحفظ «توزيع الطلبات»
--  وحفظ «طلبات المطاعم» كانا بيرجعوا PGRST202)
-- ============================================================
create or replace function staff_set_feature(p_token uuid, p_key text, p_value text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare u app_users; d jsonb;
begin
  u := _staff(p_token);
  if p_key is null or btrim(p_key) = '' then raise exception 'BADKEY'; end if;
  select data into d from settings where id = 'features';
  d := jsonb_set(coalesce(d, '{}'::jsonb), array[p_key], to_jsonb(p_value), true);
  insert into settings(id, data) values ('features', d)
    on conflict (id) do update set data = d;
  return d;
end $$;

grant execute on function staff_set_feature(uuid,text,text) to anon, authenticated;

select 'ok' as result,
  (select data from settings where id = 'features') as features_now,
  coalesce((select data->>'shop_order_flow' from settings where id='features'), 'auto') as shop_flow_now;
