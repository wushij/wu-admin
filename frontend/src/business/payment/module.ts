import type { AppModule } from '@/shared/contracts/module'

/**
 * payment 模块自注册描述。
 *
 * <p>支付为单切片结构，当前无独立路由（交易/退款弹窗由 config/settings 组合展示），
 * 仅保留自描述以对齐后端 business/payment 上下文。</p>
 */
const paymentModule = {
  name: 'payment',
} satisfies AppModule

export default paymentModule
