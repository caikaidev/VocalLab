import Foundation

enum ReadAlongGroup: String, CaseIterable, Identifiable {
    case daily = "日常", work = "职场", tech = "技术"
    var id: Self { self }
}

struct ReadAlongLesson: Identifiable {
    struct Phrase: Identifiable {
        let english: String
        let chinese: String
        var id: String { english }
    }

    let id: String
    let group: ReadAlongGroup
    let title: String
    let lines: [String]
    let phrases: [Phrase]
    let prompt: String

    static let catalog: [Self] = [
        .init(id: "late", group: .daily, title: "改约时间", lines: ["I was supposed to meet a friend for coffee, but my train stopped between stations.", "I sent her a quick message to let her know I was running late.", "I asked if we could push it back by twenty minutes.", "She said that was fine and picked a table near the window."],
              phrases: [.init(english: "running late", chinese: "要迟到了"), .init(english: "push it back", chinese: "把时间往后挪")],
              prompt: "用英文给朋友解释你为什么会晚到，并提出一个新时间。"),
        .init(id: "exchange", group: .daily, title: "退换商品", lines: ["I bought a jacket online, but the sleeves were too long.", "I took it to the shop and asked if I could exchange it for a smaller size.", "They didn't have one in stock, so the clerk offered me a refund.", "I kept the receipt until the money came back."],
              phrases: [.init(english: "in stock", chinese: "有现货"), .init(english: "offered me a refund", chinese: "提出给我退款")],
              prompt: "用英文向店员说明买了什么、哪里不合适，以及你希望怎么处理。"),
        .init(id: "direction", group: .daily, title: "问路", lines: ["I got off the bus one stop too early.", "A woman at the corner told me to go straight past the bakery and take the second left.", "I asked her to repeat the last part because the street was noisy.", "Five minutes later, I found the entrance right next to a pharmacy."],
              phrases: [.init(english: "one stop too early", chinese: "早下了一站"), .init(english: "take the second left", chinese: "第二个路口左转")],
              prompt: "用自己的话告诉别人，从公交站怎么走到目的地。"),
        .init(id: "order", group: .daily, title: "点餐时问成分", lines: ["I wanted to try the soup, but I wasn't sure what was in it.", "I asked the server whether it contained peanuts.", "He checked with the kitchen and suggested another dish instead.", "I thanked him for checking and ordered the second dish."],
              phrases: [.init(english: "what was in it", chinese: "里面有什么"), .init(english: "checked with the kitchen", chinese: "跟厨房确认")],
              prompt: "用英文询问一道菜是否含某种食材；如果有，请店员推荐替代菜。"),
        .init(id: "status", group: .work, title: "一句话讲清工作进度", lines: ["We finished the first round of testing yesterday.", "Two issues showed up, but neither of them affects existing users.", "I'm checking the more serious one this morning, and Mei is writing a test for the other.", "If both fixes pass, we'll share a new build by the end of the day."],
              phrases: [.init(english: "showed up", chinese: "出现了"), .init(english: "by the end of the day", chinese: "今天下班前")],
              prompt: "用 30 秒说清已完成什么、遇到了什么，以及什么时候给下一版。"),
        .init(id: "scope", group: .work, title: "澄清交付范围", lines: ["The request sounded simple until we asked what should happen offline.", "It turned out users needed to read old messages, not send new ones.", "That gave us a much smaller first release.", "We wrote down what was in scope and saved the rest for later."],
              phrases: [.init(english: "it turned out", chinese: "后来发现"), .init(english: "in scope", chinese: "这次范围内")],
              prompt: "解释一个模糊需求是怎么被拆成更小、能交付的版本的。"),
        .init(id: "feedback", group: .work, title: "给同事一个具体建议", lines: ["A teammate asked me to review a short demo before the meeting.", "The main idea was clear, but I had trouble seeing which action to take first.", "I suggested moving the primary button above the fold.", "We tried the new layout with another teammate before changing anything else."],
              phrases: [.init(english: "had trouble seeing", chinese: "不太看得出来"), .init(english: "above the fold", chinese: "不滚动就能看到")],
              prompt: "先肯定做得好的地方，再用英文只给一个可执行的改动建议。"),
        .init(id: "tradeoff", group: .work, title: "说明为什么延期", lines: ["We can ship on Friday if we leave out the new search filter.", "Keeping it in would mean skipping a full regression pass, and I don't think that's worth the risk.", "My suggestion is to ship the fixes first and put the filter in next week's build.", "That gives us time to test both changes properly."],
              phrases: [.init(english: "leave out", chinese: "先去掉"), .init(english: "worth the risk", chinese: "值得冒这个风险")],
              prompt: "向同事提出一个取舍：这周发哪些、延后哪些，为什么。"),
        .init(id: "cancel", group: .tech, title: "解释为什么取消旧请求", lines: ["The search screen starts a request every time the query changes.", "If an old request finishes after the latest one, it can paint stale results over the new list.", "We cancel the old work and ignore any reply that no longer matches the current query.", "The test returns the two replies in reverse order."],
              phrases: [.init(english: "stale results", chinese: "过时的结果"), .init(english: "in reverse order", chinese: "以相反顺序")],
              prompt: "用英文解释旧请求如何覆盖新结果，以及你会怎么验证修复。"),
        .init(id: "retry", group: .tech, title: "解释如何避免重复写入", lines: ["The server can save a record even if the phone never receives the reply.", "If the phone retries with a new ID, it may create a duplicate.", "We generate the ID before the first attempt and keep it when retrying.", "That way, the server can recognize the same operation without writing it twice."],
              phrases: [.init(english: "create a duplicate", chinese: "产生一条重复记录"), .init(english: "that way", chinese: "这样一来")],
              prompt: "区分『请求没成功』和『成功回执丢失』，再解释为什么重试要沿用 ID。"),
        .init(id: "audio", group: .tech, title: "解释为什么另一段音频要暂停", lines: ["One screen plays an example while another screen can start a listening exercise.", "If both keep playing, neither is easy to understand.", "We let one player own playback at a time, and pause when the system takes audio focus away.", "We test this by starting music from another app during a lesson."],
              phrases: [.init(english: "at a time", chinese: "同一时间"), .init(english: "take audio focus away", chinese: "让应用失去音频焦点")],
              prompt: "用英文说清应用内音频互斥和系统打断分别怎么处理。"),
        .init(id: "rollout", group: .tech, title: "解释发布策略", lines: ["We changed the way the app loads the first page of messages.", "Before enabling it for everyone, we turned it on for a small group and watched startup time and errors.", "The new version was faster, but a few accounts failed to load older messages.", "We paused the rollout and checked those accounts before expanding it."],
              phrases: [.init(english: "turned it on for a small group", chinese: "先给一小群用户开启"), .init(english: "paused the rollout", chinese: "暂停放量")],
              prompt: "向团队解释为什么指标变好也不能直接全量，你还会看什么。")
    ]

    var retellContext: RetellContext { RetellContext(title: title, lines: lines, prompt: prompt) }

    static func lessons(in group: ReadAlongGroup) -> [Self] {
        catalog.filter { $0.group == group }
    }
}
