import request from '@/utils/request'

// 医生工作台：当前叫号 + 今日票 + 候诊号码
export const getMyQueue = (doctorId) =>
    request({
        url: '/queue/mine',
        method: 'get',
        params: doctorId ? {doctorId: doctorId} : {}
    })

// 医生叫下一位（无候诊时返回 empty=true，大屏同步清空）
export const callNext = (doctorId) =>
    request({
        url: '/queue/next',
        method: 'post',
        data: {doctorId}
    })

// 医生叫指定患者
export const callRegistration = (registrationId, doctorId) =>
    request({
        url: '/queue/call',
        method: 'post',
        data: {registrationId: registrationId, doctorId: doctorId}
    })

// 重呼
export const recallTicket = (ticketId) =>
    request({
        url: '/queue/' + ticketId + '/recall',
        method: 'post'
    })

// 过号
export const passTicket = (ticketId) =>
    request({
        url: '/queue/' + ticketId + '/pass',
        method: 'post'
    })

// 前台只读监控（各诊室状态，姓名脱敏）
export const getQueueDesk = () =>
    request({
        url: '/queue/desk',
        method: 'get'
    })

// 大屏/预约令牌与相对地址
export const getQueueSettings = () =>
    request({
        url: '/queue/settings',
        method: 'get'
    })

// 轮换令牌 type: screen / appointment
export const resetQueueToken = (type) =>
    request({
        url: '/queue/settings/token/reset',
        method: 'post',
        data: {type}
    })
