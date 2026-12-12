-- Reservations created by the early API must be paid before staff can accept them.
INSERT INTO order_event(order_id, action, from_status, to_status, remark)
SELECT id, 'PAYMENT_REQUIRED', status, 'PENDING_PAY', '预约升级为支付确认流程，请在15分钟内完成支付'
FROM cake_order WHERE status='PENDING_ACCEPT' AND pay_status='UNPAID';
UPDATE cake_order SET status='PENDING_PAY', expires_at=DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 15 MINUTE)
WHERE status='PENDING_ACCEPT' AND pay_status='UNPAID';
