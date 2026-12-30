<?php

namespace OCA\Hereabouts\Controller;

use OCA\Hereabouts\AppInfo\Application;
use OCA\Hereabouts\Db\Group;
use OCA\Hereabouts\Db\GroupMapper;
use OCA\Hereabouts\Db\GroupMember;
use OCA\Hereabouts\Db\GroupMemberMapper;
use OCA\Hereabouts\Db\ShareMapper;
use OCP\AppFramework\Controller;
use OCP\AppFramework\Db\DoesNotExistException;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\BruteForceProtection;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\Attribute\PublicPage;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\Http\FeaturePolicy;
use OCP\AppFramework\Http\Template\PublicTemplateResponse;
use OCP\AppFramework\Http\TemplateResponse;
use OCP\AppFramework\Services\IInitialState;
use OCP\Exceptions\AppConfigTypeConflictException;
use OCP\IAppConfig;
use OCP\IConfig;
use OCP\IL10N;
use OCP\IRequest;
use OCP\IURLGenerator;
use OCP\IUserManager;

class PageController extends Controller {

	public function __construct(
		string $appName,
		IRequest $request,
		private GroupMapper $groupMapper,
		private GroupMemberMapper $groupMemberMapper,
		private ShareMapper $shareMapper,
		private IInitialState $initialState,
		private IURLGenerator $urlGenerator,
		private IUserManager $userManager,
		private IConfig $config,
		private IAppConfig $appConfig,
		private IL10N $l,
		private ?string $userId,
	) {
		parent::__construct($appName, $request);
	}

	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function index(): TemplateResponse {
		$currentUser = $this->userManager->get($this->userId);
		$displayName = $currentUser !== null ? $currentUser->getDisplayName() : $this->userId;

		// Ensures a first-time visitor has at least one group to start with;
		// the web app fetches the actual (possibly multi-group) list client-side
		// from GroupController::list() rather than through this initial state.
		$this->resolveOrCreateGroup($displayName);

		$state = [
			'currentUserId' => $this->userId,
			'currentUserDisplayName' => $displayName,
			'currentUserAvatarUrl' => '/index.php/avatar/' . urlencode($this->userId) . '/64',
			'groupsUrl' => $this->urlGenerator->linkToRoute('hereabouts.group.list'),
			'updateUrl' => $this->urlGenerator->linkToRoute('hereabouts.position.update'),
			'swUrl' => $this->urlGenerator->linkToRoute('hereabouts.page.serviceWorker'),
		];

		$this->initialState->provideInitialState('hereabouts-state', $state);

		\OCP\Util::addHeader('link', ['rel' => 'manifest', 'href' => $this->urlGenerator->linkToRoute('hereabouts.page.manifest')]);
		\OCP\Util::addHeader('meta', ['name' => 'theme-color', 'content' => '#0082c9']);
		// Nextcloud hardcodes `Referrer-Policy: no-referrer` in lib/base.php, which
		// strips the Referer header on OSM tile requests - OSM's tile usage policy
		// rejects requests with no Referer at all. A <meta name="referrer"> element
		// can relax this for the document's own outgoing requests even though the
		// HTTP header itself can't be overridden from app code.
		\OCP\Util::addHeader('meta', ['name' => 'referrer', 'content' => 'strict-origin-when-cross-origin']);

		$response = new TemplateResponse(Application::APP_ID, 'main');
		return $this->withGeolocation($response);
	}

	#[PublicPage]
	#[NoAdminRequired]
	#[NoCSRFRequired]
	#[BruteForceProtection(action: 'hereaboutsJoin')]
	public function join(string $token): TemplateResponse {
		try {
			$group = $this->groupMapper->findByToken($token);
		} catch (DoesNotExistException $e) {
			$response = new TemplateResponse('', 'error', [
				'errors' => [['error' => $this->l->t('Invite link not found')]],
			], TemplateResponse::RENDER_AS_ERROR);
			$response->setStatus(Http::STATUS_NOT_FOUND);
			$response->throttle(['join_not_found' => $token]);
			return $response;
		}

		$ownerUser = $this->userManager->get($group->getOwnerUserId());
		$ownerDisplayName = $ownerUser !== null ? $ownerUser->getDisplayName() : $group->getOwnerUserId();

		$userDisplayName = null;
		if ($this->userId !== null) {
			$currentUser = $this->userManager->get($this->userId);
			$userDisplayName = $currentUser !== null ? $currentUser->getDisplayName() : $this->userId;
		}

		$response = new PublicTemplateResponse(Application::APP_ID, 'join', [
			'group_name' => $group->getName(),
			'owner_display_name' => $ownerDisplayName,
			'guest_update_url' => $this->urlGenerator->linkToRoute('hereabouts.position.guestUpdate', ['token' => $token]),
			'guest_positions_url' => $this->urlGenerator->linkToRoute('hereabouts.group.guestPositions', ['token' => $token]),
			'accept_url' => $this->urlGenerator->linkToRoute('hereabouts.group.accept', ['token' => $token]),
			'main_url' => $this->userId !== null
				? $this->urlGenerator->linkToRoute('hereabouts.page.index')
				: null,
			'user_id' => $this->userId,
			'user_display_name' => $userDisplayName,
			'debug' => $this->config->getSystemValueBool('debug', false),
			'app_link' => $this->appLinkEnabled(),
			'sw_url' => $this->urlGenerator->linkToRoute('hereabouts.page.serviceWorker'),
		]);
		\OCP\Util::addHeader('link', ['rel' => 'manifest', 'href' => $this->urlGenerator->linkToRoute('hereabouts.page.joinManifest', ['token' => $token])]);
		\OCP\Util::addHeader('link', ['rel' => 'apple-touch-icon', 'href' => $this->urlGenerator->getAbsoluteURL($this->urlGenerator->imagePath('hereabouts', 'apple-touch-icon.png'))]);
		\OCP\Util::addHeader('meta', ['name' => 'theme-color', 'content' => '#0082c9']);
		// Nextcloud hardcodes `Referrer-Policy: no-referrer` in lib/base.php, which
		// strips the Referer header on OSM tile requests - OSM's tile usage policy
		// rejects requests with no Referer at all. A <meta name="referrer"> element
		// can relax this for the document's own outgoing requests even though the
		// HTTP header itself can't be overridden from app code.
		\OCP\Util::addHeader('meta', ['name' => 'referrer', 'content' => 'strict-origin-when-cross-origin']);

		$this->addLinkPreview(
			$this->l->t('%1$s invited you to "%2$s"', [$ownerDisplayName, $group->getName()]),
			$this->l->t('Join the group to see each other on a map and share your own location. Works in the browser, no account needed.'),
			'preview-group.png',
			$this->urlGenerator->linkToRouteAbsolute('hereabouts.page.join', ['token' => $token]),
		);

		$response->setHeaderTitle($this->l->t('Share your location'));
		$response->setFooterVisible(false);
		return $this->withGeolocation($response);
	}

	/**
	 * Nextcloud's default Feature-Policy header forbids geolocation
	 * ("geolocation 'none'"), which makes Chromium browsers refuse the
	 * browser location API on our pages (Firefox ignores the legacy
	 * header). The pages that share a location opt in for their own
	 * origin; the browser still asks the user for permission.
	 */
	private function withGeolocation(TemplateResponse $response): TemplateResponse {
		$policy = new FeaturePolicy();
		$policy->addAllowedGeoLocationDomain("'self'");
		$response->setFeaturePolicy($policy);
		return $response;
	}

	/**
	 * Open Graph tags, so chat apps (WhatsApp, Signal, Telegram, ...) show a
	 * proper preview for invite and share links instead of just "Nextcloud".
	 * Nextcloud's public layout has none of its own. Never put anything
	 * about where someone is in here: the preview is fetched by the chat
	 * service and cached there.
	 */
	private function addLinkPreview(string $title, string $description, string $image, string $url): void {
		$tags = [
			'og:type' => 'website',
			'og:site_name' => 'Hereabouts',
			'og:title' => $title,
			'og:description' => $description,
			'og:url' => $url,
			'og:image' => $this->urlGenerator->getAbsoluteURL($this->urlGenerator->imagePath(Application::APP_ID, $image)),
			'og:image:width' => '600',
			'og:image:height' => '600',
		];
		foreach ($tags as $property => $content) {
			\OCP\Util::addHeader('meta', ['property' => $property, 'content' => $content]);
		}
		\OCP\Util::addHeader('meta', ['name' => 'description', 'content' => $description]);
		\OCP\Util::addHeader('meta', ['name' => 'twitter:card', 'content' => 'summary']);
	}

	#[PublicPage]
	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function view(string $token): TemplateResponse {
		$share = null;
		try {
			$share = $this->shareMapper->findByToken($token);
		} catch (\OCP\AppFramework\Db\DoesNotExistException $e) {
			// Revoked link: rendered as an ended viewer below, not as an error page.
		}

		// Revoked or expired: the viewer shows its "link ended" overlay, so a
		// fresh load gets the same clear message as a page that was already open
		// when the link ended. The HTTP status still says 404/410.
		$ended = $share === null
			|| ($share->getExpiresAt() !== null && $share->getExpiresAt() < time());

		$ownerUser = $share !== null ? $this->userManager->get($share->getOwnerUserId()) : null;
		$ownerDisplayName = $ownerUser !== null
			? $ownerUser->getDisplayName()
			: ($share !== null ? $share->getOwnerUserId() : '');

		$state = [
			'ownerDisplayName' => $ownerDisplayName,
			'ownerAvatarUrl' => $share !== null ? '/index.php/avatar/' . urlencode($share->getOwnerUserId()) . '/64' : null,
			'positionUrl' => $share !== null ? $this->urlGenerator->linkToRoute('hereabouts.share.position', ['token' => $token]) : '',
			'expiresAt' => $share !== null ? $share->getExpiresAt() : null,
			'swUrl' => $this->urlGenerator->linkToRoute('hereabouts.page.serviceWorker'),
			'ended' => $ended,
		];

		$this->initialState->provideInitialState('hereabouts-viewer-state', $state);

		\OCP\Util::addHeader('link', ['rel' => 'manifest', 'href' => $this->urlGenerator->linkToRoute('hereabouts.page.viewerManifest', ['token' => $token])]);
		\OCP\Util::addHeader('link', ['rel' => 'apple-touch-icon', 'href' => $this->urlGenerator->getAbsoluteURL($this->urlGenerator->imagePath('hereabouts', 'apple-touch-icon.png'))]);
		\OCP\Util::addHeader('meta', ['name' => 'theme-color', 'content' => '#0082c9']);
		// Nextcloud hardcodes `Referrer-Policy: no-referrer` in lib/base.php, which
		// strips the Referer header on OSM tile requests - OSM's tile usage policy
		// rejects requests with no Referer at all. A <meta name="referrer"> element
		// can relax this for the document's own outgoing requests even though the
		// HTTP header itself can't be overridden from app code.
		\OCP\Util::addHeader('meta', ['name' => 'referrer', 'content' => 'strict-origin-when-cross-origin']);

		if (!$ended) {
			$this->addLinkPreview(
				$this->l->t('%s is sharing a live location with you', [$ownerDisplayName]),
				$share->getExpiresAt() !== null
					? $this->l->t('Open the link to see on a map where %s is right now. Your own location is not shared. The link works for a limited time.', [$ownerDisplayName])
					: $this->l->t('Open the link to see on a map where %s is right now. Your own location is not shared.', [$ownerDisplayName]),
				'preview-person.png',
				$this->urlGenerator->linkToRouteAbsolute('hereabouts.page.view', ['token' => $token]),
			);
		}

		$response = new PublicTemplateResponse(Application::APP_ID, 'viewer', []);
		$response->setHeaderTitle($ended
			? $this->l->t('Live location')
			: $ownerDisplayName . ' — ' . $this->l->t('Live location'));
		$response->setFooterVisible(false);
		if ($ended) {
			$response->setStatus($share === null ? Http::STATUS_NOT_FOUND : Http::STATUS_GONE);
		}
		return $response;
	}

	#[PublicPage]
	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function serviceWorker(): TemplateResponse {
		$response = new TemplateResponse(Application::APP_ID, 'sw', [], TemplateResponse::RENDER_AS_BLANK);
		$response->addHeader('Content-Type', 'application/javascript');
		$response->addHeader('Service-Worker-Allowed', $this->urlGenerator->linkToRoute('hereabouts.page.index'));
		return $response;
	}

	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function manifest(): DataResponse {
		return $this->buildManifest(
			name: 'Hereabouts',
			startUrl: $this->urlGenerator->linkToRoute('hereabouts.page.index'),
			scope: $this->urlGenerator->linkToRoute('hereabouts.page.index'),
		);
	}

	#[PublicPage]
	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function viewerManifest(string $token): DataResponse {
		try {
			$share = $this->shareMapper->findByToken($token);
			$ownerUser = $this->userManager->get($share->getOwnerUserId());
			$name = ($ownerUser !== null ? $ownerUser->getDisplayName() : $share->getOwnerUserId()) . ' — Live location';
		} catch (DoesNotExistException $e) {
			$name = 'Hereabouts';
		}
		$url = $this->urlGenerator->linkToRoute('hereabouts.page.view', ['token' => $token]);
		return $this->buildManifest(name: $name, startUrl: $url, scope: $url);
	}

	#[PublicPage]
	#[NoAdminRequired]
	#[NoCSRFRequired]
	public function joinManifest(string $token): DataResponse {
		$url = $this->urlGenerator->linkToRoute('hereabouts.page.join', ['token' => $token]);
		return $this->buildManifest(name: 'Share location', startUrl: $url, scope: $url);
	}

	private function buildManifest(string $name, string $startUrl, string $scope): DataResponse {
		$iconBase = $this->urlGenerator->getAbsoluteURL($this->urlGenerator->imagePath('hereabouts', ''));
		$manifest = [
			'name' => $name,
			'short_name' => 'Hereabouts',
			'description' => 'Live location sharing',
			'start_url' => $startUrl,
			'scope' => $scope,
			'display' => 'standalone',
			'background_color' => '#ffffff',
			'theme_color' => '#0082c9',
			'icons' => [
				['src' => $iconBase . 'icon-192.png', 'sizes' => '192x192', 'type' => 'image/png'],
				['src' => $iconBase . 'icon-512.png', 'sizes' => '512x512', 'type' => 'image/png'],
				['src' => $iconBase . 'app.svg',      'sizes' => 'any',     'type' => 'image/svg+xml'],
			],
		];
		$response = new DataResponse($manifest);
		$response->addHeader('Content-Type', 'application/manifest+json');
		return $response;
	}

	/**
	 * Find the group this user owns, or one they've joined. Auto-creates if neither exists.
	 */
	private function resolveOrCreateGroup(string $displayName): Group {
		// Prefer owned group
		$owned = $this->groupMapper->findByOwner($this->userId);
		if (count($owned) > 0) {
			return $owned[0];
		}

		// Fall back to a joined group
		foreach ($this->groupMemberMapper->findByUser($this->userId) as $membership) {
			try {
				return $this->groupMapper->find($membership->getGroupId());
			} catch (DoesNotExistException $e) {
				continue;
			}
		}

		// First visit: auto-create a group and add the owner as a member
		$group = new Group();
		$group->setName($displayName . "'s location");
		$group->setOwnerUserId($this->userId);
		$group->setToken(bin2hex(random_bytes(16)));
		$group->setCreatedAt(time());
		$group = $this->groupMapper->insert($group);

		$member = new GroupMember();
		$member->setGroupId($group->getId());
		$member->setUserId($this->userId);
		$member->setJoinedAt(time());
		$this->groupMemberMapper->insert($member);

		return $group;
	}

	/**
	 * Whether the invite page offers "Open in the Hereabouts app" (Android).
	 * Off unless the admin turns it on, because the companion app isn't in
	 * any store yet:
	 *   occ config:app:set hereabouts app_link --value=true --type=boolean
	 * A value stored with another type would make getValueBool() throw, and
	 * that mustn't break the invite page, so it counts as off.
	 */
	private function appLinkEnabled(): bool {
		try {
			return $this->appConfig->getValueBool(Application::APP_ID, 'app_link', false);
		} catch (AppConfigTypeConflictException $e) {
			return false;
		}
	}
}
