package kr.priceit.clickpulse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 폰이 AI 말을 그대로 믿지 않도록 하는 규칙. 안드로이드 없이 시험할 수 있게 글자만 다룬다. */
public final class AgentRules {
    private AgentRules() {}

    private static final Set<String> SUPPORTED = new HashSet<>(Arrays.asList(
        "com.google.android.deskclock","com.sec.android.app.clockpackage","com.android.deskclock",
        "com.google.android.calendar","com.samsung.android.calendar","com.android.calendar",
        "com.google.android.calculator","com.sec.android.app.popupcalculator","com.android.calculator2",
        "com.google.android.keep","com.samsung.android.app.notes","com.samsung.android.app.reminder",
        "com.google.android.apps.maps","com.google.android.apps.photos","com.sec.android.gallery3d",
        "com.google.android.apps.nbu.files","com.sec.android.app.myfiles","com.google.android.documentsui",
        "com.google.android.contacts","com.samsung.android.app.contacts","com.google.android.gm",
        "com.google.android.apps.messaging","com.samsung.android.messaging","com.google.android.youtube",
        "com.google.android.apps.docs","com.samsung.android.weather","com.google.android.apps.weather"));
    static boolean supported(String pkg) { return SUPPORTED.contains(pkg) && !systemScreen(pkg); }
    static boolean replyApp(String pkg) {
        return "com.google.android.apps.messaging".equals(pkg) || "com.samsung.android.messaging".equals(pkg);
    }
    // --- 마지막 버튼 ---
    // 어느 화면에서든 누르면 되돌리기 어려운 말
    private static final String HARD = "결제|구매|주문|송금|이체|입금|출금|충전|환불|발송|전송|보내기|삭제|탈퇴|해지|승인|확정|공유|통화|전화걸기|발주|발주확인|비우기";
    // 등록이나 제출은 화면 종류와 상관없이 사람이 직접 한다.
    private static final String FORM = "등록|제출|게시|신청|업로드|작성완료";
    private static final String TAIL = "(?:하기|처리|처리하기|완료하기|요청하기|할게요|하시겠습니까)?$";
    private static final Pattern FINAL = Pattern.compile("(?:" + HARD + ")" + TAIL
        + "|(?:결제|구매|주문|발송|환불|삭제|발주확인|승인|확정)(?:하기|처리)|(?:지금|바로)(?:결제|구매|주문)|동의하고|일괄처리$");
    private static final Pattern FINAL_FORM = Pattern.compile("(?:" + FORM + ")" + TAIL);
    private static final Pattern FINAL_EN = Pattern.compile(
        "\\b(?:pay|buy|purchase|order now|place order|checkout|send|submit|delete|remove|transfer|call|post|publish|confirm|unsubscribe)\\b");

    /** 마지막 버튼과 의미가 불분명한 확인은 직접 누르도록 한다. */
    public static boolean finalButton(String label, boolean form) {
        if (label == null) return true;
        String en = label.toLowerCase(Locale.ROOT).trim();
        String t = en.replaceAll("[\\s·.,!?()\\[\\]<>:：|]+", "");
        if (t.isEmpty()) return true;
        return t.matches("확인|예|네|계속|완료|동의|ok|yes|continue|done") || FINAL.matcher(t).find() || FINAL_FORM.matcher(t).find() || FINAL_EN.matcher(en).find()
            || t.matches(".*(?:"+HARD+"|"+FORM+"|저장|동의|허가|허용|로그인|인증|신고|답장|취소|예약|수락).*");
    }

    /** 검색 칸인지 확인한다. 엔터나 제출 동작은 실행하지 않는다. */
    public static boolean searchField(String label, String id) {
        String t = ((label == null ? "" : label) + " " + (id == null ? "" : id)).toLowerCase(Locale.ROOT);
        return t.matches("(?s).*(검색|찾기|찾아|search|query|find).*");
    }

    /** 비밀번호나 결제 화면인지 입력칸과 버튼 이름으로만 본다. 문자함과 고객 글에는 이런 말이 흔하다. */
    static boolean lockedScreen(String name, boolean field) {
        String t = name.toLowerCase(Locale.ROOT).trim();
        return field ? t.matches("(?s).*(?:비밀\\s*번호|인증\\s*번호|카드\\s*번호|계좌\\s*번호|본인\\s*인증|password|passcode|payment|checkout|verification.code).*")
            : t.matches("결제하기|송금하기|본인인증|payment|checkout");
    }

    // Samsung exposes the previous answer as the formula plus an accessibility suffix.
    static String formula(String text) throws Failure {
        String n=text.trim().replaceFirst("(?i)\\s+(계산 결과|계산식|수식|결과 미리보기|result)$","")
                .replace("더하기","+").replace("빼기","-").replace("곱하기","*").replace("마이너스","-")
                .replace('×','*').replace('−','-').replace(" ","");
        if (n.isEmpty()) return "";
        if (!n.matches("-?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:[+*-](?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)?)?"))
            throw new Failure(Failure.Reason.READ);
        return n.replace(",","");
    }
    // --- 숫자 대조 ---
    private static final Pattern NUMBER = Pattern.compile("[0-9][0-9,]*(?:\\.[0-9]+)?");
    private static String norm(String number) {
        String v = number.replace(",", "");
        if (v.indexOf('.') >= 0) v = v.replaceFirst("0+$", "").replaceFirst("\\.$", "");
        v = v.replaceFirst("^0+(?=[0-9])", "");
        return v;
    }
    public static List<String> numbers(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text == null ? "" : text);
        while (m.find()) out.add(norm(m.group()));
        return out;
    }
    // --- 쓸 수 없는 앱 ---
    private static final Pattern MONEY = Pattern.compile(
        "은행|뱅크|뱅킹|증권|투자|카드$|페이$|페이\\b|지갑|월렛|인증|비밀번호|보안|백신|홈택스|정부24|여권|bank|wallet|\\bpay\\b|\\botp\\b|\\bpass\\b|authenticator|password|vault");
    private static final Pattern MONEY_PKG = Pattern.compile("(?:^|\\.)(?:[a-z]*bank[a-z]*|[a-z]*pay|securities|otp|wallet|authenticator2?)(?:\\.|$)");
    private static final Set<String> SYSTEM = new HashSet<>(Arrays.asList(
        "com.android.systemui", "android", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.intentresolver", "com.google.android.packageinstaller", "com.android.settings",
        "com.samsung.android.incallui", "com.android.incallui", "com.google.android.dialer", "com.samsung.android.dialer"));

    /** 이름만 봐도 돈·인증 앱이면 사용자가 켜려 해도 켜 주지 않는다. */
    public static boolean moneyApp(String label, String pkg) {
        return MONEY.matcher((label == null ? "" : label).toLowerCase(Locale.ROOT).trim()).find()
            || MONEY_PKG.matcher((pkg == null ? "" : pkg).toLowerCase(Locale.ROOT)).find();
    }
    /** 전화·권한 창처럼 폰이 띄운 화면. 뒤로 가기도 하지 않고 멈춘다. */
    public static boolean systemScreen(String pkg) { return SYSTEM.contains(pkg); }

    /** 앱 이름 견주기. 띄어쓰기와 대소문자는 무시한다. */
    public static String plain(String name) {
        return (name == null ? "" : name).toLowerCase(Locale.ROOT).replaceAll("[\\s·._\\-()]+", "").replaceAll("(?:앱|어플|어플리케이션)$", "");
    }
}
