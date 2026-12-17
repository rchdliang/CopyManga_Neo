import UIKit
import UserNotifications
import BackgroundTasks
import CopyMangaShared

@main
final class CopyMangaNeoAppDelegate: UIResponder, UIApplicationDelegate, UNUserNotificationCenterDelegate, IosDownloadActivity {
    private var liveID: String?
    private var liveTask: BGTask?
    private var requested = false
    private var lastProgress: Int32 = 0
    private var lastSubtitle = ""
    private var lastRefresh: TimeInterval = 0

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        IosDownloads.shared.install(activity: self)
        #if compiler(>=6.2)
        if #available(iOS 26.0, *), let bundle = Bundle.main.bundleIdentifier,
           let permitted = Bundle.main.object(forInfoDictionaryKey: "BGTaskSchedulerPermittedIdentifiers") as? [String] {
            // A sideloader can change CFBundleIdentifier without rewriting the permitted identifiers.
            let prefix = bundle + ".downloads.live."
            let id = prefix + "queue"
            if permitted.contains(prefix + "*"), BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: .main, launchHandler: { [weak self] task in
                guard let self, self.requested, let live = task as? BGContinuedProcessingTask else {
                    task.setTaskCompleted(success: false)
                    return
                }
                self.liveTask = live
                live.expirationHandler = { [weak self, weak live] in
                    DispatchQueue.main.async {
                        guard let self, let live, self.liveTask === live else { return }
                        self.finishDownload(success: false)
                        IosDownloads.shared.continuedExpired()
                    }
                }
                live.progress.totalUnitCount = 100
                live.progress.completedUnitCount = Int64(self.lastProgress)
                IosDownloads.shared.continuedStarted()
            }) {
                liveID = id
            }
        }
        #endif
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler(notification.request.identifier == "downloads.progress" ? [.list] : [.banner, .list, .sound])
    }

    func updateDownload(percent: Int32, subtitle: String) {
        #if compiler(>=6.2)
        guard #available(iOS 26.0, *), let id = liveID else { return }
        let now = ProcessInfo.processInfo.systemUptime
        let changed = percent != lastProgress || (subtitle != lastSubtitle && now - lastRefresh >= 2)
        if liveTask != nil && !changed { return }
        lastRefresh = now
        lastProgress = percent
        lastSubtitle = subtitle
        if let live = liveTask as? BGContinuedProcessingTask {
            live.progress.completedUnitCount = Int64(percent)
            live.updateTitle("正在下载", subtitle: subtitle)
        } else if !requested && UIApplication.shared.applicationState == .active {
            requested = true
            let request = BGContinuedProcessingTaskRequest(identifier: id, title: "正在下载", subtitle: subtitle)
            request.strategy = .fail
            // Busy, unavailable or re-signed devices still use the iOS 16 execution path.
            try? BGTaskScheduler.shared.submit(request)
        }
        #endif
    }

    func finishDownload(success: Bool) {
        if let live = liveTask {
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), success, let activity = live as? BGContinuedProcessingTask {
                activity.progress.completedUnitCount = activity.progress.totalUnitCount
            }
            #endif
            live.expirationHandler = nil
            live.setTaskCompleted(success: success)
        } else if requested, let id = liveID {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: id)
        }
        liveTask = nil
        requested = false
    }

    func application(
        _ application: UIApplication,
        configurationForConnecting session: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: "Main", sessionRole: session.role)
        configuration.delegateClass = CopyMangaSceneDelegate.self
        return configuration
    }

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        window?.rootViewController?.supportedInterfaceOrientations ?? .allButUpsideDown
    }
}

final class CopyMangaSceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let scene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: scene)
        // The native reader container is the actual root, so UIKit honors its window policies.
        window.rootViewController = ReaderHostingController()
        self.window = window
        window.makeKeyAndVisible()
    }
}
