/**
 * MD5 加密工具函数
 * 用于登录密码加密传输，避免明文传输
 */

import md5Lib from 'js-md5'

export function md5(password) {
  return md5Lib(password).toLowerCase()
}

export default {
  md5
}
