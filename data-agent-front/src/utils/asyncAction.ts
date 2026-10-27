import { message } from 'antd'

export type RunActionOptions<T> = {
  successMessage?: string
  onSuccess?: (result: T) => void | Promise<void>
}

/** 执行异步请求：成功后再提示，失败由 axios 拦截器或调用方处理 */
export async function runAction<T>(
  fn: () => Promise<T>,
  options?: RunActionOptions<T>,
): Promise<T> {
  const result = await fn()
  if (options?.successMessage) {
    message.success(options.successMessage)
  }
  if (options?.onSuccess) {
    await options.onSuccess(result)
  }
  return result
}
