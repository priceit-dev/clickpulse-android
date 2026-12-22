package kr.priceit.clickpulse;

import org.json.JSONObject;
import java.io.IOException;

/** Only fixed, local messages may cross the UI boundary. */
final class Failure extends IOException {
    enum Reason {
        MANUAL("결제·등록·전송·삭제는 직접 해 주세요. 대신 입력까지만 할 수 있어요."),
        FORMAT("한 가지씩 시켜 주세요. 예를 들어 ‘열어 줘’, ‘사과 검색해 줘’, ‘오늘 출고된다고 답장 써 줘’처럼요."),
        APP("선택한 앱을 확인해 주세요. 허용한 앱에서만 실행할 수 있어요."),
        ACCESS("화면 조작 연결이 끊겼어요. 휴대폰 설정의 접근성에서 ClickPulse를 껐다 켜 주세요."),
        CHANGED("화면이 바뀌었거나 잠겨서 중단했어요."),
        FIELD("비어 있는 입력칸 하나를 찾지 못했어요. 원하는 칸을 열어 주세요."),
        READ("지금 화면에서 요청한 값을 하나로 확인하지 못했어요."),
        LOGIN("ChatGPT에 다시 로그인해 주세요."),
        CANCEL("로그인을 취소했어요. 다시 시도할 수 있어요."),
        TIMEOUT("로그인 시간이 지났어요. 앱에서 다시 시작해 주세요."),
        IDENTITY("계정을 확인하지 못했어요. 처음부터 다시 로그인해 주세요."),
        SCOPE("ChatGPT 사용 권한이 없어요. 다시 로그인하고 구독 사용을 허용해 주세요."),
        LIMIT("ChatGPT 구독 또는 이 앱의 사용 한도에 닿았어요. 사용량을 확인해 주세요."),
        CONFIG("앱의 요청 방식이나 연결 설정에 문제가 있어요. 개발자에게 문의해 주세요."),
        ACCOUNT("이 계정이나 워크스페이스에서는 ChatGPT 구독을 쓸 수 없어요."),
        MODEL("사용할 수 있는 모델이 없어요. 설정에서 모델 목록을 다시 확인해 주세요."),
        LATER("지금은 연결이 원활하지 않아요. 잠시 후 다시 시도해 주세요."),
        INCOMPLETE("답변이 끝까지 도착하지 않아 멈췄어요."),
        UNSAFE("요청과 화면이 일치하는지 확인할 수 없어 멈췄어요."),
        WRITE("이 말로는 답장을 쓰지 않았어요. 고객에게 할 말을 다시 적어 주세요."),
        KEY("개인 API 키와 사용 한도를 확인해 주세요."),
        STOP("작업을 중단했어요."),
        VAULT("휴대폰에서 로그인 정보를 안전하게 열 수 없어요.");
        final String message;
        Reason(String s) { message = s; }
    }
    final Reason reason;
    Failure(Reason r) { super(r.message); reason = r; }
    static String message(Throwable err) {
        return err instanceof Failure ? err.getMessage() : Reason.LATER.message;
    }
    static Failure api(int status, JSONObject error) {
        String code = error == null ? "" : error.optString("code", "");
        if (code.startsWith("chatpass_v2_") || "subscription_sharing_unsupported_capability".equals(code) ||
                "subscription_sharing_route_not_supported".equals(code)) return new Failure(Reason.CONFIG);
        if ("subscription_sharing_usage_limit_exceeded".equals(code) || status == 429)
            return new Failure(Reason.LIMIT);
        if ("subscription_sharing_usage_unavailable".equals(code)) return new Failure(Reason.LATER);
        if ("subscription_sharing_user_not_eligible".equals(code))
            return new Failure(Reason.ACCOUNT);
        if (status == 401 || "subscription_sharing_invalid_user".equals(code)) return new Failure(Reason.LOGIN);
        if ("model_not_found".equals(code)) return new Failure(Reason.MODEL);
        if (status==400 || status==403) return new Failure(Reason.CONFIG);
        return new Failure(Reason.LATER);
    }
}
