/**
 * MD5 加密工具函数
 * 用于登录密码加密传输，避免明文传输
 */

import SparkMD5 from 'spark-md5'

export function md5(input: string): string {
  return SparkMD5.hash(input).toLowerCase()
}
