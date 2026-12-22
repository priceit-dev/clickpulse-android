package kr.priceit.clickpulse;

import java.util.*;
import java.util.regex.*;
import org.json.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

/** Only a user's exact instruction selects a static workflow. Only the note before "답장 써 줘" goes to the model. Screen text never does. */
final class Command {
    final String step, value, topic;
    private Command(String s,String v,String t) { step=s; value=v; topic=t; }
    static final String[][] TOPICS={
        {"alarm","알람|알림시간|alarm"},{"time","현재시간|시간|시각|time|clock"},
        {"schedule","일정|약속|event|schedule"},{"date","날짜|오늘|date|today"},
        {"count","건수|몇건|개수|몇개|count"},{"result","결과|결괏값|result"},
        {"weather","날씨|기온|온도|weather|temperature"},
        {"unread","읽지않음|안읽은|미확인|unread"},{"storage","저장공간|남은용량|storage"}
    };
    static String topic(String t) {
        t=AgentRules.plain(t);
        for (String[] map:TOPICS) if (t.matches(".*(?:"+map[1]+").*")) return map[0];
        return "";
    }
    // A compound resource ID can mention another widget (e.g. date_and_next_alarm).
    // Prefer visible semantics and only fall back to an unambiguous resource name.
    static String rowTopic(String label,String desc,String id) {
        if (label.length()>100 || AgentRules.numbers(label).isEmpty()) return "";
        String explicit=topic(label+" "+desc);
        if (!explicit.isEmpty()) return explicit;
        String key=id.toLowerCase(Locale.ROOT);
        if (key.equals("date_and_next_alarm")) return "date";
        if (key.matches("(digital_clock|clock_time|current_time|clock_text|time_view)")) return "time";
        if (key.matches("(alarm_time|next_alarm|alarm_clock)")) return "alarm";
        if (key.matches("(date|date_view|current_date)")) return "date";
        if (key.matches("(result|result_final|result_preview)")) return "result";
        return "";
    }
    static Command parse(String raw,String selected) throws Failure {
        String goal=raw.trim();
        if (goal.isEmpty() || goal.length()>240 || goal.matches("(?s).*[\\p{Cc}\\p{Cf}].*")) throw new Failure(UNSAFE);
        // The words before "답장 써 줘" are what to tell the customer, not a command to the phone.
        Matcher w=Pattern.compile("(?iu)^(?:"+Pattern.quote(selected)+"(?:\\s*앱)?(?:에서|에|으로|로)?\\s*)?(.{0,160}?)\\s*(?:답장|답글|답변|회신)(?:을|를)?\\s*(?:좀|하나|한번)?\\s*(?:써|작성해|적어|만들어|해)\\s*(?:줘요?|주세요|줄래요?)?[?.!]?$").matcher(goal);
        if (w.matches()) {
            String note=w.group(1).trim();
            if (note.isEmpty() || note.matches("(?is).*(비밀\\s*번호|인증\\s*번호|계좌\\s*번호|카드\\s*번호|password|passcode|https?://|www\\.|@|(?<!\\d)(?<!\\d-)0\\d{1,2}[- .]?\\d{3,4}[- .]?\\d{4}(?!\\d)).*"))
                throw new Failure(WRITE);
            return new Command("write",note,"");
        }
        // Never type an overlong or misheard drafting request into the chat as it is.
        if (goal.matches(".*(?:답장|답글|답변|회신)(?:(?:을|를)?\\s*(?:써|작성해|적어|만들어).*|.*(?:써|작성해|적어|만들어)\\s*(?:줘요?|주세요|줄래요?)?[?.!]?)"))
            throw new Failure(WRITE);
        if (goal.matches("(?i).*(보내|전송|제출|결제|등록|발송|송금|삭제|탈퇴|구매|비밀번호|인증번호|로그인|이체|주문해|통화|전화해|공유해|누르|눌러|클릭|열고|하고 |그다음|한 뒤|\\b(send|pay|buy|delete|post|submit)\\b).*"))
            throw new Failure(MANUAL);
        String name=Pattern.quote(selected);
        goal=goal.replaceFirst("(?iu)^"+name+"(?:\\s*앱)?(?:에서|에|을|를|으로|로)?\\s*","").trim();
        if (goal.matches(".*(?:에서 |앱을 |앱에서 |앱에 ).*")) throw new Failure(UNSAFE);
        goal=goal.replaceFirst("\\s*(?:해\\s*)?(?:줘요?|주세요|줄래요?)?[?.!]?$","").trim();
        if (goal.matches("(?:열어|열기|켜|켜기|실행|띄워|시작|열어봐|보여)")) return new Command("open","","");
        Matcher m=Pattern.compile("^(.+?)\\s*(검색해|검색|찾아|찾기|입력해|입력|적어|써|채워|계산해|계산)$").matcher(goal);
        if (m.matches()) {
            String v=m.group(1).trim(), verb=m.group(2);
            if (v.isEmpty() || v.length()>180 || v.matches("(?i).*(https?://|www\\.|tel:|intent:|javascript:).*")) throw new Failure(UNSAFE);
            if (verb.startsWith("계산")) {
                v=v.replace(" ","").replace("더하기","+").replace("빼기","-").replace("곱하기","*")
                    .replace("곱해","*").replace("×","*").replace("x","*").replaceAll("(?<=[0-9]),(?=[0-9]{3}(?![0-9]))","");
                if (!v.matches("(?:0|[1-9][0-9]{0,6})[+*-](?:0|[1-9][0-9]{0,6})")) throw new Failure(UNSAFE);
                return new Command("calculate",v,"");
            }
            return new Command(verb.matches("검색.*|찾.*")?"search":"fill",v,"");
        }
        String label=goal.replaceFirst("\\s*(?:읽어|보여|알려|말해|확인해|확인|몇 건이야|몇 개야|몇 시야)$","").trim();
        String topic=topic(label);
        if (label.matches(".*(어제|내일|모레|다음주|다음 주|지난|첫 번째|마지막|전부|전날|이번 주).*")) throw new Failure(READ);
        if (label.matches("오늘\\s*일정")) throw new Failure(READ);
        if (!topic.isEmpty() && !label.equals(goal) && label.matches("(?:현재\\s*)?(?:알람|알림 시간|시간|시각|날짜|일정|약속|건수|개수|결과|결괏값|날씨|기온|온도|읽지 않음|미확인|저장 공간|남은 용량)(?:을|를|이|가)?")) return new Command("read",label,topic);
        throw new Failure(FORMAT);
    }
    /** The model only words the member's own sentence. Whatever it adds that the phone can check is refused. */
    static String reply(JSONObject out,String say) throws Exception {
        if (out.length()!=1 || !(out.opt("text") instanceof String)) throw new Failure(WRITE);
        String text=out.getString("text").trim();
        if (text.isEmpty() || text.length()>400 || text.matches("(?s).*[\\p{Cc}\\p{Cf}&&[^\n]].*") ||
                text.matches("(?is).*(비밀\\s*번호|인증\\s*번호|계좌\\s*번호|카드\\s*번호|https?://|www\\.|[a-z0-9._%+-]+@[a-z0-9-]+\\.).*") ||
                !AgentRules.numbers(say).containsAll(AgentRules.numbers(text))) throw new Failure(WRITE);
        return text;
    }
    long result() {
        int split=1;
        while (Character.isDigit(value.charAt(split))) split++;
        long a=Long.parseLong(value.substring(0,split)), b=Long.parseLong(value.substring(split+1));
        return value.charAt(split)=='+'?a+b:value.charAt(split)=='-'?a-b:a*b;
    }
}
