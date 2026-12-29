package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Set;

/**
 * Words that say nothing about a period because every entry has them: common English and Hindi
 * words, Hindi in Devanagari and as it is typed in Roman letters. "Words of this period" and
 * "Most used words" leave them out. Hindi words that are also an English word with a meaning of
 * its own ("ham", "log", "pen") are not in the list.
 */
final class CommonWords {

  private static final String ENGLISH = """
      a about above across actually after again against ago all almost alone along already also
      although always am among an and another any anybody anymore anyone anything anyway anywhere
      are aren't around as ask asked at away back be became because become been before began begin
      behind being below best better between big bit both bring brought but by call called came can
      cannot can't come comes coming could couldn't day days decided did didn't didnt different do
      does doesn't doesnt doing done don't dont down during each early either else end ended enough
      especially etc even evening ever every everybody everyone everything everywhere far feel
      feeling feels felt few finally find first for found from full further gave get gets getting
      give given go goes going gone gonna good got great had hadn't half happen happened hard has
      hasn't have haven't having he hello her here hers herself hey hi him himself his hour hours how
      however i if im in inside instead into is isn't it its itself just keep keeps kept kind knew
      know known knows last late later least leave left less let lets like liked likely little ll
      long look looked looking looks lot lots made make makes making many may maybe me mean means
      meant might mine minute minutes month months more morning most mostly much must mustn't my
      myself near nearly need needed needs neither never new next night no nobody none noon nor not
      nothing now nowhere of off often oh ok okay old on once one ones only onto or other others
      ought our ours ourselves out over own part past per perhaps please possible pretty put quite
      rather re really right said same saw say saying says second see seeing seem seemed seems seen
      several shall she should shouldn't show since small so some somebody somehow someone something
      sometime sometimes somewhere soon start started still stop stopped stuff such sure take taken
      takes taking talk talked tell than thank thanks that the their theirs them themselves then
      there therefore these they thing things think thinking third this those though thought three
      through throughout till time times to today together told tomorrow tonight too took toward
      towards tried try trying turned two under until up upon us use used using usual usually ve
      very via wait want wanted wants was wasn't way we week weeks well went were weren't what
      whatever when whenever where wherever whether which while who whoever whole whom whose why will
      with within without won't wont would wouldn't yeah year years yes yesterday yet you your yours
      yourself yourselves
      monday tuesday wednesday thursday friday saturday sunday
      january february march april june july august september october november december
      four five six seven eight nine ten
      """;

  private static final String HINDI = """
      अगर अच्छा अच्छी अच्छे अपना अपनी अपने अब अभी आ आई आए आओ आगे आज आता आती आते आदि आना आप आपका
      आपकी आपके आपको आया आये इतना इतनी इतने इन इनका इनकी इनके इनको इन्हें इस इसका इसकी इसके इसको
      इसने इसमें इसलिए इससे इसे उन उनका उनकी उनके उनको उनसे उन्हें उन्होंने उस उसका उसकी उसके उसको
      उसने उसमें उससे उसे ऊपर एक ऐसा ऐसी ऐसे ओर और कई कब कभी कर करके करता करती करते करना करने करनी
      करूँ करूंगा करूंगी करें करेंगे कल कहा कहाँ कहां कहीं कहते का काफी काफ़ी कि कितना कितनी कितने किया
      किस किसी किसका किसको की कुछ के केवल को कोई कौन क्या क्यों क्योंकि गई गए गया गयी गये घंटे चाहिए
      चाहता चाहती चाहते छोटा जब जरूर ज़रूर जहाँ जहां जा जाए जाएगा जाओ जाता जाती जाते जाना जाने जितना
      जिस जिसका जिसकी जिसके जिसमें जिसे जैसा जैसी जैसे जो ज्यादा ज़्यादा ठीक तक तब तरफ तरह तीन तुम
      तुम्हारा तुम्हारी तुम्हारे तुम्हें तू तेरा तेरी तेरे तो था थी थीं थे थोड़ा थोड़ी थोड़े दिन दिनों
      दिया दी दूसरा दूसरी दूसरे दे देख देखा देता देना दो दोनों द्वारा नहीं ना नीचे ने पर परंतु पहला
      पहली पहले पास पीछे फिर बड़ा बड़ी बड़े बस बहुत बाकी बात बातें बाद बार बाहर बिना बिल्कुल बीच भी
      भर मगर मत मुझको मुझसे मुझे में मेरा मेरी मेरे मैं मैंने यदि यह यहाँ यहां यही या ये रखा रहा रही
      रहे रहता रहती रहते रात लग लगता लगती लगभग लगा लगी लगे लिए लिया ली लेकर लेकिन लेना लोग लोगों व
      वह वहाँ वहां वही वाला वाली वाले वे वैसे वो शाम शायद शुरू सकता सकती सकते सब सबसे सभी समय साथ
      सारा सारी सारे सिर्फ सिर्फ़ सुबह से सो हम हमारा हमारी हमारे हमें हमने हर हाँ हां ही हुआ हुई हुए हूँ
      हूं है हैं हो होगा होगी होंगे होता होती होते होना होने
      सोमवार मंगलवार बुधवार गुरुवार शुक्रवार शनिवार रविवार
      """;

  private static final String HINDI_IN_ROMAN_LETTERS = """
      aa aaj aaya aayi aaye aao aap aapka aapke aapki aapko aata aati aate aana aage aisa aise aisi
      ab abhi acha achha accha achi achhi acchi ache achhe acche agar apna apne apni aur aya bahar
      baad baar baat baatein bada bade badi bahot bahut baki bas bata beech bhi bilkul bina bohot
      bohut chahiye chalo chal chota de dekh dekha dekho dena dete deta deti di din dino diya
      dono dusra dusre dusri ek fir phir gaya gaye gayi gya gyi ghante haan haa hai hain hamara
      hamare hamari hame hamein hamen har hi ho hoga hogi honge hona hone hota hote hoti hu hua hue
      hui hum humara humare humari humein humko humne hun hoon idhar in inka inke inki inko is iska
      iske iski isko isliye isme isne isse itna itne itni ja jaa jab jaise jaisa jaisi jana jane jao
      jata jate jati jaye jayega jo jis jise jiska jyada zyada ka kaafi kafi kab kabhi kahan kaha
      kahin kai kaisa kaise kaisi kal kar karke karna karne karni karo karta karte karti karu karunga
      karungi karenge kaun ke keh kehna kha khud ki kis kisi kisko kitna kitne kitni kiya ko koi kuch
      kuchh kya kyu kyun kyon kyunki kyuki lag laga lagi lage lagta lagti lagbhag le lekin lekar lena
      liya liye logo logon main maine magar mai mat mein mera mere meri mujhe mujhko mujhse na
      naa nahi nahin nai ne neeche nhi par pas paas pata pe pehla pehle pehli poora pura puri
      raha rahe rahi raat rehna rha rhe rhi sab sabse sabhi saath sath sakta sakte sakti samay
      sara sare sari se shaam sham shayad shuru sirf subah tab tak tarah teen tera tere teri tha the
      theek thik thi thoda thode thodi thodasa to toh tu tum tumhara tumhare tumhari tumhe tumhein
      tumko udhar un unka unke unki unko unhone unhe unse upar us uska uske uski usko usme usne usse
      vaha vahan vahi vo waha wahan wahi waisa waise wala wale wali wo woh ya yaar yaha yahan yahi ye
      yeh zara
      somvar mangalvar budhvar guruvar shukravar shanivar ravivar itwar
      """;

  private static final Set<String> WORDS = new HashSet<>(1500);

  static {
    for (String list : new String[]{ENGLISH, HINDI, HINDI_IN_ROMAN_LETTERS}) {
      for (String word : list.trim().split("\\s+")) WORDS.add(TextFold.fold(word));
    }
  }

  private CommonWords() {}

  /**
   * @param word folded ({@link TextFold}); short forms count as the word before the apostrophe
   *             ("today's", "I'm")
   */
  static boolean contains(@NonNull String word) {
    String plain = word.replace('\u2019', '\'');
    if (WORDS.contains(plain)) return true;
    int apostrophe = plain.indexOf('\'');
    if (apostrophe < 0) return false;
    String stem = plain.substring(0, apostrophe);
    return stem.length() == 1 || WORDS.contains(stem);
  }
}
