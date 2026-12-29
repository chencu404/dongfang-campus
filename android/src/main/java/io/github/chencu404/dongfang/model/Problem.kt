package io.github.chencu404.dongfang.model

import kotlinx.serialization.Serializable
import java.io.IOException
import java.util.concurrent.CancellationException
import javax.net.ssl.SSLException

@Serializable
enum class Problem(val message: String) {
    NETWORK("暂时连不上教务系统，请检查网络或校园网。"),
    TLS("无法验证学校服务器的安全证书，已停止连接。"),
    SERVER("学校服务暂时不可用，请稍后再试。"),
    BUSY("学校暂时限制了请求，请稍后再试。"),
    LOGIN("登录未通过，请核对学号和密码，避免连续尝试。"),
    CAPTCHA("请输入学校显示的验证码。"),
    SECOND_FACTOR("本次登录需要额外验证或信息确认，请在学校教务系统完成后再试。"),
    ACCOUNT_LOCKED("学校暂时限制了登录，请稍后再试，或联系教务处。"),
    EXPIRED("教务登录已过期，请重新登录后继续同步。"),
    ACCOUNT("课表与当前学号不一致，已停止同步。"),
    AUTH_FORMAT("学校登录流程已变化，未提交密码。请使用学校教务入口核实。"),
    TABLE_FORMAT("无法识别学校返回的课表，未替换本地记录。"),
    CALENDAR("无法确定当前学期，请在学校教务系统核对默认学期。"),
    EMPTY("学校本次返回空课表，已保留上次同步的课程。"),
    LOCAL("本机加密存储不可用，请解锁设备后重试。"),
    UNKNOWN("暂时无法完成操作，请稍后重试。");

    val invalidatesSession get() = this == EXPIRED || this == ACCOUNT || this == SECOND_FACTOR
}

class CampusException(val problem: Problem) : Exception(problem.name)
fun reject(problem: Problem): Nothing = throw CampusException(problem)
fun Exception.problem(): Problem = when (this) {
    is CancellationException -> throw this
    is CampusException -> problem
    is SSLException -> Problem.TLS
    is IOException -> Problem.NETWORK
    else -> Problem.UNKNOWN
}
