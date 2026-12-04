package com.example.data.model

object CurriculumCatalog {
    val phrases: List<PracticePhrase> = listOf(
        PracticePhrase(
            id = "daily_coffee",
            level = PhraseLevel.DAILY,
            titleZh = "精品咖啡点单",
            englishText = "Could I have an iced oat milk latte with light ice, please?",
            chineseMeaning = "请问可以给我一杯少冰的冰燕麦拿铁吗？",
            ipaUs = "/kʊd aɪ hæv ən aɪst oʊt mɪlk ˈlɑːteɪ wɪð laɪt aɪs pliːz/",
            ipaUk = "/kʊd aɪ hæv ən aɪst əʊt mɪlk ˈlɑːteɪ wɪð laɪt aɪs pliːz/",
            focusHintZh = "注意 Could I 连读与 oat /oʊt/ 双元音饱满度，句尾 please 语调轻扬。"
        ),
        PracticePhrase(
            id = "daily_weather",
            level = PhraseLevel.DAILY,
            titleZh = "自然寒暄天气",
            englishText = "It looks like it's going to clear up later this afternoon.",
            chineseMeaning = "看起来今天下午晚些时候天会放晴。",
            ipaUs = "/ɪt lʊks laɪk ɪts ˈɡoʊɪŋ tə klɪr ʌp ˈleɪtər ðɪs ˌæftərˈnuːn/",
            ipaUk = "/ɪt lʊks laɪk ɪts ˈɡəʊɪŋ tə klɪər ʌp ˈleɪtə ðɪs ˌɑːftəˈnuːn/",
            focusHintZh = "留意 looks like、clear up 连读，以及 this 咬舌音 /ð/ 的清晰度。"
        ),
        PracticePhrase(
            id = "daily_directions",
            level = PhraseLevel.DAILY,
            titleZh = "礼貌问路",
            englishText = "Excuse me, could you tell me the quickest way to the central station?",
            chineseMeaning = "打扰一下，能告诉我到中央车站最快怎么走吗？",
            ipaUs = "/ɪkˈskjuːz mi kʊd juː tel mi ðə ˈkwɪkɪst weɪ tə ðə ˈsentrəl ˈsteɪʃən/",
            ipaUk = "/ɪkˈskjuːz miː kʊd juː tel miː ðə ˈkwɪkɪst weɪ tə ðə ˈsentrəl ˈsteɪʃən/",
            focusHintZh = "could you 可自然同化为 /kʊdʒu/，central 中间 /t/ 避免过度重读。"
        ),
        PracticePhrase(
            id = "fluency_linking",
            level = PhraseLevel.FLUENCY,
            titleZh = "弱读与连读节拍",
            englishText = "I've been meaning to catch up with you for a couple of weeks.",
            chineseMeaning = "这几周我一直想找你好好叙叙旧。",
            ipaUs = "/aɪv bɪn ˈmiːnɪŋ tə kætʃ ʌp wɪð juː fər ə ˈkʌpəl əv wiːks/",
            ipaUk = "/aɪv biːn ˈmiːnɪŋ tə kætʃ ʌp wɪð juː fər ə ˈkʌpəl əv wiːks/",
            focusHintZh = "重点练 for a couple of 的弱读节拍 /fərə ˈkʌpələv/，重音落在 meaning、catch、weeks。"
        ),
        PracticePhrase(
            id = "fluency_th_contrast",
            level = PhraseLevel.FLUENCY,
            titleZh = "咬舌音与清浊对比",
            englishText = "Although the weather was freezing, they walked through three quiet neighborhoods.",
            chineseMeaning = "尽管天气刺骨寒冷，他们还是步行穿过了三个宁静的街区。",
            ipaUs = "/ɔːlˈðoʊ ðə ˈweðər wəz ˈfriːzɪŋ ðeɪ wɔːkt θruː θriː ˈkwaɪət ˈneɪbərhʊdz/",
            ipaUk = "/ɔːlˈðəʊ ðə ˈweðə wəz ˈfriːzɪŋ ðeɪ wɔːkt θruː θriː ˈkwaɪət ˈneɪbəhʊdz/",
            focusHintZh = "区分浊音 /ð/（Although, weather, they）与清音 /θ/（through, three）。"
        ),
        PracticePhrase(
            id = "fluency_thoughtful",
            level = PhraseLevel.FLUENCY,
            titleZh = "长句意群停顿",
            englishText = "What really surprised me wasn't the cost, but how smoothly everything came together.",
            chineseMeaning = "真正让我惊讶的不是费用，而是所有事情都衔接得如此顺畅。",
            ipaUs = "/wʌt ˈrɪəli sərˈpraɪzd mi ˈwʌzənt ðə kɔːst bʌt haʊ ˈsmuːðli ˈevriθɪŋ keɪm təˈɡeðər/",
            ipaUk = "/wɒt ˈrɪəli səˈpraɪzd miː ˈwɒzənt ðə kɒst bʌt haʊ ˈsmuːðli ˈevriθɪŋ keɪm təˈɡeðə/",
            focusHintZh = "在 cost 后做微停顿并用轻微升调引出转折 but，突出 smoothly 的拖长感。"
        ),
        PracticePhrase(
            id = "biz_standup",
            level = PhraseLevel.BUSINESS,
            titleZh = "项目站会同步",
            englishText = "We wrapped up the API migration yesterday, and we're ready to start integration testing.",
            chineseMeaning = "我们昨天完成了接口迁移，现在准备好开始集成测试了。",
            ipaUs = "/wi ræpt ʌp ði ˌeɪpiːˈaɪ maɪˈɡreɪʃən ˈjestərdeɪ ænd wɪr ˈredi tə stɑːrt ˌɪntəˈɡreɪʃən ˈtestɪŋ/",
            ipaUk = "/wiː ræpt ʌp ði ˌeɪpiːˈaɪ maɪˈɡreɪʃən ˈjestədeɪ ænd wɪə ˈredi tə stɑːt ˌɪntɪˈɡreɪʃən ˈtestɪŋ/",
            focusHintZh = "wrapped up 爆破连读为 /ræptʌp/，注意 migration 与 integration 重音位置。"
        ),
        PracticePhrase(
            id = "biz_proposal",
            level = PhraseLevel.BUSINESS,
            titleZh = "温和提出建议",
            englishText = "Before we finalize the timeline, could we double-check the edge cases with design?",
            chineseMeaning = "在最终敲定排期前，我们可以和设计团队再核对一下边界情况吗？",
            ipaUs = "/bɪˈfɔːr wi ˈfaɪnəlaɪz ðə ˈtaɪmlaɪn kʊd wi ˈdʌbəl tʃek ði edʒ ˈkeɪsɪz wɪð dɪˈzaɪn/",
            ipaUk = "/bɪˈfɔː wiː ˈfaɪnəlaɪz ðə ˈtaɪmlaɪn kʊd wiː ˈdʌbəl tʃek ði edʒ ˈkeɪsɪz wɪð dɪˈzaɪn/",
            focusHintZh = "finalize 重音在第一音节，edge cases 复数尾音 /ɪz/ 要发完整。"
        ),
        PracticePhrase(
            id = "biz_interview",
            level = PhraseLevel.BUSINESS,
            titleZh = "英文面试亮点陈述",
            englishText = "By simplifying the onboarding flow, our team boosted weekly retention by eighteen percent.",
            chineseMeaning = "通过简化新手引导流程，我们团队将周留存率提升了百分之十八。",
            ipaUs = "/baɪ ˈsɪmpləfaɪɪŋ ði ˈɑːnbɔːrdɪŋ floʊ aʊər tiːm ˈbuːstɪd ˈwiːkli rɪˈtenʃən baɪ ˌeɪˈtiːn pərˈsent/",
            ipaUk = "/baɪ ˈsɪmplɪfaɪɪŋ ði ˈɒnbɔːdɪŋ fləʊ aʊə tiːm ˈbuːstɪd ˈwiːkli rɪˈtenʃən baɪ ˌeɪˈtiːn pəˈsent/",
            focusHintZh = "eighteen 重音在第二音节 /eɪˈtiːn/，避免与 eighty 混淆。"
        )
    )

    val scenarios: List<DialogueScenario> = listOf(
        DialogueScenario(
            id = "cafe_order",
            titleZh = "街角精品咖啡馆",
            subtitleZh = "定制饮品、奶类与甜度",
            roleDescription = "A warm, friendly barista at an artisan specialty coffee shop.",
            openingLineEn = "Good morning! Welcome to Cedar Roasters. What can I get started for you today?",
            openingLineZh = "早上好！欢迎来到雪松烘焙咖啡馆。今天想点些什么？",
            difficultyLabel = "轻松日常",
            starterHints = listOf(
                "Could I get an iced oat milk latte, please?",
                "What's your seasonal special today?"
            )
        ),
        DialogueScenario(
            id = "hotel_checkin",
            titleZh = "精品酒店前台入住",
            subtitleZh = "核对预订、升房与延迟退房",
            roleDescription = "A polite, attentive front-desk concierge at a boutique hotel.",
            openingLineEn = "Welcome! Checking in with us today? May I have the name on your reservation?",
            openingLineZh = "欢迎光临！您今天办理入住吗？请问您的预订姓名是？",
            difficultyLabel = "旅行实用",
            starterHints = listOf(
                "Hi, I have a reservation under Alex Chen for two nights.",
                "Is it possible to request a quiet room on a higher floor?"
            )
        ),
        DialogueScenario(
            id = "tech_interview",
            titleZh = "英文产品与技术面试",
            subtitleZh = "自我介绍与项目难点追问",
            roleDescription = "An encouraging, sharp hiring manager interviewing a candidate for a senior role.",
            openingLineEn = "Thanks for joining today! To kick things off, could you walk me through a recent project you're proud of?",
            openingLineZh = "感谢今天来面试！先从你最近最自豪的一个项目聊起好吗？",
            difficultyLabel = "职场进阶",
            starterHints = listOf(
                "Recently, I led the redesign of our mobile checkout experience.",
                "One project I'm proud of was cutting our app's startup latency in half."
            )
        ),
        DialogueScenario(
            id = "restaurant_dining",
            titleZh = "西餐厅点餐与忌口",
            subtitleZh = "询问招牌菜与过敏原沟通",
            roleDescription = "A charming server at a modern neighborhood bistro.",
            openingLineEn = "Evening! Have you had a chance to look at the menu, or would you like to hear tonight's specials?",
            openingLineZh = "晚上好！您看过菜单了吗，还是想先听听今晚的主厨推荐？",
            difficultyLabel = "轻松日常",
            starterHints = listOf(
                "I'd love to hear tonight's specials, please.",
                "Do you have any nut-free or vegetarian recommendations?"
            )
        ),
        DialogueScenario(
            id = "airport_boarding",
            titleZh = "机场值机与转机沟通",
            subtitleZh = "托运行李、选座与改签咨询",
            roleDescription = "A calm, helpful airline check-in agent at an international terminal.",
            openingLineEn = "Hello! Where are you flying to today, and will you be checking any bags?",
            openingLineZh = "您好！请问今天飞往哪里，有需要托运的行李吗？",
            difficultyLabel = "旅行实用",
            starterHints = listOf(
                "I'm flying to London, and I have one suitcase to check.",
                "Would there happen to be a window seat available?"
            )
        ),
        DialogueScenario(
            id = "free_talk",
            titleZh = "自由英语闲聊室",
            subtitleZh = "聊电影、科技、旅行或任何想法",
            roleDescription = "An engaging, thoughtful native English conversation partner.",
            openingLineEn = "Hey! Great to chat with you. What's been on your mind lately—anything exciting you've been reading, watching, or working on?",
            openingLineZh = "嗨！很高兴和你聊天。最近有什么让你觉得有意思的事，比如正在看什么书、电影或者在忙什么项目？",
            difficultyLabel = "自由发挥",
            starterHints = listOf(
                "I've been trying to build a daily habit of practicing spoken English.",
                "I just watched an amazing sci-fi movie over the weekend."
            )
        )
    )
}
