import SwiftUI
import UserNotifications

@main
struct DailyRoutineApp: App {
    @StateObject private var store = RoutineStore()
    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(store)
                .preferredColorScheme(.light)
        }
    }
}

struct RoutineTask: Identifiable, Codable, Equatable {
    var id = UUID()
    var title: String
    var emoji: String = "✓"
    var done = false
    var date: String? = nil
    var needsDecision = false
    var isTemporary: Bool { date != nil }
}

struct HabitDay: Identifiable, Codable {
    var id = UUID()
    var date: String
    var completed: [String]
    var missed: [String]
}

@MainActor
final class RoutineStore: ObservableObject {
    @Published var habits: [RoutineTask] = []
    @Published var temporary: [RoutineTask] = []
    @Published var history: [HabitDay] = []
    @Published var activationHour = 8
    @Published var activationMinute = 0
    @Published var interval = 60
    @Published var deadlineHour = 21
    @Published var deadlineMinute = 0
    @Published var theme = 0
    @Published var showHistory = false
    @Published var showSettings = false

    private let defaults = UserDefaults.standard
    private let dayKey = "routine.day"
    private let themes = ["Botanical", "Sky", "Lavender", "Forest"]
    var today: String { Self.key(Date()) }
    var completedCount: Int { habits.filter(\.done).count + temporary.filter { $0.date == today && $0.done }.count }
    var totalCount: Int { habits.count + temporary.filter { $0.date == today }.count }
    var allDone: Bool { totalCount == 0 || completedCount == totalCount }
    var hasStarted: Bool { completedCount > 0 }
    var deadlineLabel: String {
        var c = Calendar.current.dateComponents([.hour, .minute], from: Date())
        c.hour = deadlineHour; c.minute = deadlineMinute
        return (Calendar.current.date(from: c) ?? Date()).formatted(date: .omitted, time: .shortened)
    }
    var activationLabel: String {
        var c = Calendar.current.dateComponents([.hour, .minute], from: Date())
        c.hour = activationHour; c.minute = activationMinute
        let d = Calendar.current.date(from: c) ?? Date()
        return d.formatted(date: .omitted, time: .shortened)
    }
    var palette: [Color] {
        switch theme {
        case 1: return [Color(red:0.91,green:0.95,blue:0.97), Color(red:0.16,green:0.29,blue:0.35), Color(red:0.33,green:0.54,blue:0.61)]
        case 2: return [Color(red:0.95,green:0.92,blue:0.97), Color(red:0.32,green:0.25,blue:0.40), Color(red:0.55,green:0.45,blue:0.66)]
        case 3: return [Color(red:0.91,green:0.95,blue:0.89), Color(red:0.19,green:0.29,blue:0.22), Color(red:0.39,green:0.53,blue:0.37)]
        default: return [Color(red:0.96,green:0.94,blue:0.89), Color(red:0.21,green:0.28,blue:0.23), Color(red:0.42,green:0.54,blue:0.41)]
        }
    }

    init() {
        habits = Self.load([RoutineTask].self, key: "routine.habits") ?? []
        temporary = Self.load([RoutineTask].self, key: "routine.temporary") ?? []
        history = Self.load([HabitDay].self, key: "routine.history") ?? []
        activationHour = defaults.object(forKey:"routine.hour") as? Int ?? 8
        activationMinute = defaults.object(forKey:"routine.minute") as? Int ?? 0
        interval = defaults.object(forKey:"routine.interval") as? Int ?? 60
        deadlineHour = defaults.object(forKey:"routine.deadlineHour") as? Int ?? 21
        deadlineMinute = defaults.object(forKey:"routine.deadlineMinute") as? Int ?? 0
        theme = defaults.object(forKey:"routine.theme") as? Int ?? 0
        if habits.isEmpty && defaults.data(forKey:"routine.habits") == nil {
            habits = []
            persist()
        }
        configureNotificationActions()
        rollDayIfNeeded()
    }

    static func key(_ date: Date) -> String {
        let f = DateFormatter(); f.calendar = Calendar(identifier:.gregorian); f.dateFormat = "yyyyMMdd"
        return f.string(from: date)
    }
    static func load<T: Decodable>(_ type:T.Type,key:String)->T? {
        guard let data = UserDefaults.standard.data(forKey:key) else { return nil }
        return try? JSONDecoder().decode(type, from:data)
    }
    func persist() {
        if let d = try? JSONEncoder().encode(habits) { defaults.set(d,forKey:"routine.habits") }
        if let d = try? JSONEncoder().encode(temporary) { defaults.set(d,forKey:"routine.temporary") }
        if let d = try? JSONEncoder().encode(history) { defaults.set(d,forKey:"routine.history") }
        defaults.set(activationHour,forKey:"routine.hour")
        defaults.set(activationMinute,forKey:"routine.minute")
        defaults.set(interval,forKey:"routine.interval")
        defaults.set(deadlineHour,forKey:"routine.deadlineHour")
        defaults.set(deadlineMinute,forKey:"routine.deadlineMinute")
        defaults.set(theme,forKey:"routine.theme")
    }
    func rollDayIfNeeded() {
        let previous = defaults.string(forKey:dayKey)
        guard previous != today else { return }
        if let previous, !previous.isEmpty {
            let record = HabitDay(date:previous,
                completed:habits.filter(\.done).map(\.title),
                missed:habits.filter { !$0.done }.map(\.title))
            history.removeAll { $0.date == previous }; history.insert(record,at:0)
        }
        habits.indices.forEach { habits[$0].done = false }
        temporary.removeAll { task in
            guard let d = task.date, d < today else { return false }
            return task.done || task.needsDecision
        }
        temporary.indices.forEach { if let d = temporary[$0].date, d < today { temporary[$0].needsDecision = true } }
        defaults.set(today,forKey:dayKey)
        persist()
    }
    func toggle(_ task: RoutineTask) {
        if let i = habits.firstIndex(where:{$0.id == task.id}) { habits[i].done.toggle() }
        if let i = temporary.firstIndex(where:{$0.id == task.id}) { temporary[i].done.toggle() }
        persist()
        if allDone { cancelReminder() }
    }
    func move(_ task: RoutineTask, by offset: Int) {
        if let i = habits.firstIndex(where: { $0.id == task.id }) {
            let j = i + offset; guard habits.indices.contains(j) else { return }; habits.swapAt(i, j)
        } else if let i = temporary.firstIndex(where: { $0.id == task.id }) {
            let peers = temporary.indices.filter { temporary[$0].date == task.date }
            guard let position = peers.firstIndex(of: i) else { return }
            let target = position + offset; guard peers.indices.contains(target) else { return }
            temporary.swapAt(i, peers[target])
        }
        persist()
    }
    func addHabit(_ title:String) { let t=title.trimmingCharacters(in:.whitespacesAndNewlines); guard !t.isEmpty else{return}; habits.append(RoutineTask(title:t)); persist() }
    func addTemporary(_ title:String, date:Date = Date()) {
        let t=title.trimmingCharacters(in:.whitespacesAndNewlines); guard !t.isEmpty else{return}
        temporary.append(RoutineTask(title:t,date:Self.key(date))); persist()
    }
    func delete(_ task:RoutineTask) { habits.removeAll{$0.id == task.id}; temporary.removeAll{$0.id == task.id}; persist() }
    func update(_ task:RoutineTask,title:String) {
        if let i=habits.firstIndex(where:{$0.id == task.id}) { habits[i].title=title }
        if let i=temporary.firstIndex(where:{$0.id == task.id}) { temporary[i].title=title }
        persist()
    }
    func resolveOldTask(_ task:RoutineTask, keep:Bool, date:Date?) {
        guard let i=temporary.firstIndex(where:{$0.id == task.id}) else{return}
        if keep, let date { temporary[i].date=Self.key(date); temporary[i].needsDecision=false; temporary[i].done=false }
        else { temporary.remove(at:i) }
        persist()
    }
    func setActivation(_ date:Date) {
        let c=Calendar.current.dateComponents([.hour,.minute],from:date)
        activationHour=c.hour ?? 8; activationMinute=c.minute ?? 0; persist()
    }
    func setDeadline(_ date: Date) {
        let c = Calendar.current.dateComponents([.hour, .minute], from: date)
        deadlineHour = c.hour ?? 21; deadlineMinute = c.minute ?? 0
        var cutoffParts = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        cutoffParts.hour = deadlineHour; cutoffParts.minute = deadlineMinute
        if deadlineHour == 0 && deadlineMinute == 0 { cutoffParts.day = (cutoffParts.day ?? 1) + 1 }
        if let cutoff = Calendar.current.date(from: cutoffParts), cutoff > Date() {
            defaults.removeObject(forKey: "routine.deadlineProcessed")
            history.removeAll { $0.date == today }
        } else { processDeadlineIfNeeded() }
        persist(); scheduleDeadlineNotification()
    }
    func processDeadlineIfNeeded() {
        var c = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        c.hour = deadlineHour; c.minute = deadlineMinute
        if deadlineHour == 0 && deadlineMinute == 0 { c.day = (c.day ?? 1) + 1 }
        guard let cutoff = Calendar.current.date(from: c), Date() >= cutoff else { return }
        guard defaults.string(forKey: "routine.deadlineProcessed") != today else { return }
        let record = HabitDay(date: today, completed: habits.filter(\.done).map(\.title), missed: habits.filter { !$0.done }.map(\.title))
        history.removeAll { $0.date == today }; history.insert(record, at: 0)
        temporary.indices.forEach { if temporary[$0].date == today && !temporary[$0].done { temporary[$0].needsDecision = true } }
        defaults.set(today, forKey: "routine.deadlineProcessed")
        cancelReminder(); persist()
    }
    private func scheduleDeadlineNotification() {
        var c = DateComponents(); c.hour = deadlineHour; c.minute = deadlineMinute
        let content = makeChecklistNotification(title: "Daily cutoff reached", body: "Your reminders have stopped. Open Daily Routine to review unfinished temporary tasks.")
        let trigger = UNCalendarNotificationTrigger(dateMatching: c, repeats: true)
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "routine.deadline", content: content, trigger: trigger))
    }
    private func configureNotificationActions() {
        let openChecklist = UNNotificationAction(
            identifier: "OPEN_ROUTINE_CHECKLIST",
            title: "Open checklist",
            options: [.foreground]
        )
        let category = UNNotificationCategory(
            identifier: "ROUTINE_CHECKLIST",
            actions: [openChecklist],
            intentIdentifiers: [],
            options: []
        )
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }

    private func makeChecklistNotification(title: String, body: String) -> UNMutableNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.categoryIdentifier = "ROUTINE_CHECKLIST"
        content.userInfo = ["destination": "checklist"]
        content.interruptionLevel = .timeSensitive
        return content
    }

    func requestReminder(after minutes:Int? = nil) {
        let delay=minutes ?? interval
        let center = UNUserNotificationCenter.current()
        let content = makeChecklistNotification(title: "A gentle reminder", body: "Your Daily Routine checklist is waiting. Tap to open it.")
        center.requestAuthorization(options: [.alert, .sound, .badge, .timeSensitive]) { granted, _ in
            guard granted else { return }
            center.getPendingNotificationRequests { pending in
                let old = pending.map(\.identifier).filter { $0.hasPrefix("routine.reminder.") }
                center.removePendingNotificationRequests(withIdentifiers: old)
                let now = Date()
                var dc = Calendar.current.dateComponents([.year, .month, .day], from: now)
                dc.hour = self.deadlineHour; dc.minute = self.deadlineMinute
                if self.deadlineHour == 0 && self.deadlineMinute == 0 { dc.day = (dc.day ?? 1) + 1 }
                guard let cutoff = Calendar.current.date(from: dc), cutoff > now else { return }
                let minutes = max(1, delay)
                var next = now.addingTimeInterval(TimeInterval(minutes * 60))
                var index = 0
                while next <= cutoff && index < 60 {
                    let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(60, next.timeIntervalSince(now)), repeats: false)
                    center.add(UNNotificationRequest(identifier: "routine.reminder.\(index)", content: content, trigger: trigger))
                    index += 1; next = next.addingTimeInterval(TimeInterval(minutes * 60))
                }
            }
        }
    }
    func cancelReminder() {
        UNUserNotificationCenter.current().getPendingNotificationRequests { pending in
            let ids = pending.map(\.identifier).filter { $0.hasPrefix("routine.reminder.") }
            UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids)
        }
    }
    func requestMorningNotification() {
        var components=DateComponents()
        components.hour=activationHour
        components.minute=activationMinute
        let content=makeChecklistNotification(
            title:"Good morning",
            body:"Your Daily Routine checklist is ready. Tap to open it."
        )
        let center=UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound, .timeSensitive]) { granted, _ in
            guard granted else { return }
            let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: true)
            center.add(UNNotificationRequest(identifier: "routine.morning", content: content, trigger: trigger))
            self.scheduleDeadlineNotification()
        }
    }
}

struct ContentView: View {
    @EnvironmentObject var store: RoutineStore
    @Environment(\.scenePhase) private var scenePhase
    @State private var rescheduleDate = Calendar.current.date(byAdding: .day, value: 1, to: Date()) ?? Date()
    @State private var newTitle = ""
    @State private var newTemporary = ""
    @State private var showAddHabit = false
    @State private var showAddTemporary = false
    @State private var editingTask: RoutineTask?
    @State private var editText = ""
    @State private var showOldTask: RoutineTask?
    @State private var showSnooze = false
    @State private var activationDate = Calendar.current.date(from:DateComponents(hour:8,minute:0)) ?? Date()
    @State private var deadlineDate = Calendar.current.date(from:DateComponents(hour:21,minute:0)) ?? Date()
    private var ink: Color { store.palette[1] }
    private var accent: Color { store.palette[2] }

    var body: some View {
        ZStack {
            store.palette[0].ignoresSafeArea()
            VStack(spacing:12) {
                VStack(spacing:7) {
                    Text("A LITTLE SPACE FOR YOURSELF  •  \(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)).uppercased())")
                        .font(.system(size:10,weight:.bold,design:.rounded)).tracking(1.1).foregroundStyle(accent)
                    Text("A calmer start,\none habit at a time.")
                        .font(.system(size:27,weight:.regular,design:.serif)).multilineTextAlignment(.center).foregroundStyle(ink)
                    HStack(spacing:10) {
                        Button { activationDate=Calendar.current.date(from:DateComponents(hour:store.activationHour,minute:store.activationMinute)) ?? Date(); deadlineDate=Calendar.current.date(from:DateComponents(hour:store.deadlineHour,minute:store.deadlineMinute)) ?? Date(); store.showSettings=true } label: {
                            Label("Morning · \(store.activationLabel)",systemImage:"sunrise").font(.system(size:12,weight:.semibold))
                                .frame(maxWidth:.infinity).padding(12).background(.white.opacity(0.75),in:Capsule())
                        }
                        Button { store.theme=(store.theme+1)%4; store.persist() } label: {
                            Label(["Botanical","Sky","Lavender","Forest"][store.theme],systemImage:"sparkles").font(.system(size:12,weight:.semibold))
                                .frame(maxWidth:.infinity).padding(12).background(.white.opacity(0.75),in:Capsule())
                        }
                    }.foregroundStyle(ink)
                    Button { store.showHistory=true } label: { Label("View habit history",systemImage:"book.closed").font(.system(size:12,weight:.semibold)).foregroundStyle(accent) }
                Text("Reminders until \(store.deadlineLabel)").font(.system(size:11,weight:.semibold)).foregroundStyle(accent)
                }.padding(.top,8)

                ScrollView {
                    VStack(alignment:.leading,spacing:14) {
                        VStack(alignment:.leading,spacing:12) {
                            HStack {
                                Text("YOUR DAILY CHECKLIST").font(.system(size:12,weight:.bold)).tracking(1).foregroundStyle(accent)
                                Spacer()
                                Text("\(store.completedCount) / \(store.totalCount) complete").font(.system(size:12,weight:.semibold)).foregroundStyle(ink)
                            }
                            Text("Small promises, one at a time.").font(.system(size:13)).foregroundStyle(ink.opacity(0.8))
                            ForEach(store.habits) { task in taskRow(task) }
                            Button { newTitle=""; showAddHabit=true } label: {
                                Label("Add habit",systemImage:"plus.circle.fill").font(.system(size:14,weight:.semibold)).foregroundStyle(accent).frame(maxWidth:.infinity,alignment:.leading).padding(.top,4)
                            }
                        }.padding(17).background(.white.opacity(0.82),in:RoundedRectangle(cornerRadius:25))

                        VStack(alignment:.leading,spacing:12) {
                            HStack {
                                Text("TODAY'S TEMPORARY TASKS").font(.system(size:12,weight:.bold)).tracking(1).foregroundStyle(accent)
                                Spacer()
                                Text("For today").font(.system(size:11)).foregroundStyle(ink.opacity(0.6))
                            }
                            ForEach(store.temporary.filter{$0.date == store.today}) { task in taskRow(task) }
                            Button { newTemporary=""; showAddTemporary=true } label: {
                                Label("Add temporary task",systemImage:"plus.circle.fill").font(.system(size:14,weight:.semibold)).foregroundStyle(accent)
                            }
                        }.padding(17).background(.white.opacity(0.82),in:RoundedRectangle(cornerRadius:25))
                    }.padding(.vertical,5)
                }

                VStack(spacing:8) {
                    Text("KEEP ME ON TRACK").font(.system(size:11,weight:.bold)).tracking(1).foregroundStyle(accent)
                    HStack(spacing:9) {
                        Button { store.requestReminder() } label: {
                            Text("Remind me after \(store.interval >= 60 ? "\(store.interval/60) hr\(store.interval%60 == 0 ? "" : " \(store.interval%60) min")" : "\(store.interval) min")")
                                .font(.system(size:13,weight:.bold)).frame(maxWidth:.infinity).padding(14).background(accent,in:RoundedRectangle(cornerRadius:16)).foregroundStyle(.white)
                        }.disabled(!store.hasStarted || store.allDone)
                        Button("Change") { showSnooze=true }.font(.system(size:12,weight:.bold)).padding(13).background(accent.opacity(0.16),in:RoundedRectangle(cornerRadius:14)).foregroundStyle(ink)
                    }
                    if store.allDone {
                        Text("Everything is complete. Enjoy the rest of your day.").font(.system(size:11)).foregroundStyle(ink)
                    } else if !store.hasStarted {
                        Text("Complete at least one task to enable reminders.").font(.system(size:11)).foregroundStyle(ink.opacity(0.75))
                    }
                }.padding(.bottom,4)
            }.padding(.horizontal,17)
        }
        .alert("Add a habit",isPresented:$showAddHabit) {
            TextField("Habit name",text:$newTitle)
            Button("Add") { store.addHabit(newTitle) }
            Button("Cancel",role:.cancel){}
        }
        .alert("Add a temporary task",isPresented:$showAddTemporary) {
            TextField("Task name",text:$newTemporary)
            Button("Add") { store.addTemporary(newTemporary) }
            Button("Cancel",role:.cancel){}
        }
        .alert("Edit task",isPresented:Binding(get:{editingTask != nil},set:{if !$0{editingTask=nil}})) {
            TextField("Task name",text:$editText)
            Button("Save") { if let task=editingTask { store.update(task,title:editText) }; editingTask=nil }
            Button("Cancel",role:.cancel){editingTask=nil}
        }
        .confirmationDialog("Reminder interval",isPresented:$showSnooze,titleVisibility:.visible) {
            ForEach([25,45,60,90,120],id:\.self) { m in
                Button(m < 60 ? "\(m) minutes" : m == 60 ? "1 hour" : "\(m/60) hour \(m%60 == 0 ? "" : "\(m%60) minutes")") {
                    store.interval=m; store.persist()
                }
            }
            Button("Cancel",role:.cancel){}
        }
        .sheet(isPresented:$store.showSettings) {
            NavigationStack { Form {
                DatePicker("Morning activation",selection:$activationDate,displayedComponents:.hourAndMinute)
                DatePicker("Stop reminders at",selection:$deadlineDate,displayedComponents:.hourAndMinute)
                Text("Choose any time up to midnight. Reminders stop at this time each day.").font(.footnote).foregroundStyle(.secondary)
                Button("Save settings") { store.setActivation(activationDate); store.setDeadline(deadlineDate); store.requestMorningNotification(); store.showSettings=false }
            }.navigationTitle("Settings").toolbar { ToolbarItem(placement:.topBarTrailing){Button("Done"){store.showSettings=false}} } }
                .presentationDetents([.medium])
        }
        .sheet(isPresented:$store.showHistory) {
            NavigationStack { List {
                if store.history.isEmpty { Text("Your habit history will appear here at the end of each day.").foregroundStyle(.secondary) }
                ForEach(store.history) { day in
                    Section(day.date) {
                        ForEach(day.completed,id:\.self) { Text("✓  \($0)") }
                        ForEach(day.missed,id:\.self) { Text("○  \($0)").foregroundStyle(.secondary) }
                    }
                }
            }.navigationTitle("Habit history").toolbar { ToolbarItem(placement:.topBarTrailing){Button("Done"){store.showHistory=false}} } }
        }
        .task {
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 30_000_000_000)
                store.processDeadlineIfNeeded()
            }
        }
        .onAppear {
            store.rollDayIfNeeded(); store.processDeadlineIfNeeded(); store.requestMorningNotification()
            if let old = store.temporary.first(where: { $0.needsDecision }) { showOldTask = old }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                store.rollDayIfNeeded(); store.processDeadlineIfNeeded()
                if showOldTask == nil, let old = store.temporary.first(where: { $0.needsDecision }) { showOldTask = old }
            }
        }
        .sheet(item: $showOldTask) { task in
            NavigationStack {
                Form {
                    Section("Unfinished temporary task") {
                        Text(task.title).font(.headline)
                        Text("This task was not completed by your daily reminder deadline. You can delete it or choose another date.").font(.footnote).foregroundStyle(.secondary)
                    }
                    DatePicker("Schedule for", selection: $rescheduleDate, in: Date()..., displayedComponents: .date)
                    Button("Schedule for selected date") {
                        store.resolveOldTask(task, keep: true, date: rescheduleDate)
                        showOldTask = store.temporary.first(where: { $0.needsDecision && $0.id != task.id })
                    }
                    Button("Delete task", role: .destructive) {
                        store.resolveOldTask(task, keep: false, date: nil)
                        showOldTask = store.temporary.first(where: { $0.needsDecision })
                    }
                }
                .navigationTitle("Review task")
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Later") { showOldTask = nil } } }
            }
            .presentationDetents([.medium, .large])
        }
    }

    @ViewBuilder private func taskRow(_ task:RoutineTask)->some View {
        HStack(spacing:11) {
            Button { store.toggle(task) } label: {
                Image(systemName:task.done ? "checkmark.circle.fill":"circle")
                    .font(.system(size:23)).foregroundStyle(task.done ? accent : ink.opacity(0.35))
            }
            Text(task.title).font(.system(size:15,weight:.medium)).foregroundStyle(ink)
                .strikethrough(task.done, color:ink.opacity(0.5))
            Spacer(minLength:2)
            Menu {
                Button("Move up",systemImage:"arrow.up") { store.move(task, by: -1) }
                Button("Move down",systemImage:"arrow.down") { store.move(task, by: 1) }
                Button("Edit",systemImage:"pencil") { editingTask=task; editText=task.title }
                Button("Delete",systemImage:"trash",role:.destructive) { store.delete(task) }
            } label: { Image(systemName:"ellipsis").foregroundStyle(ink.opacity(0.6)).padding(8) }
        }.padding(.vertical,3)
    }
}
