import request from './request'

export default {
  supplierLogin: (data) => {
    return request.post('/api/supplier/auth/login', data).then(res => res.data)
  },

  storeLogin: (data) => {
    return request.post('/api/store/auth/login', data).then(res => res.data)
  },

  supplierLogout: () => {
    return request.post('/api/supplier/auth/logout')
  },

  storeLogout: () => {
    return request.post('/api/store/auth/logout')
  }
}
