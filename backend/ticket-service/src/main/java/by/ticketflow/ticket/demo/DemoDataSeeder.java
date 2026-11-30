package by.ticketflow.ticket.demo;

import by.ticketflow.ticket.admin.domain.GroupMember;
import by.ticketflow.ticket.admin.domain.GroupMemberId;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.admin.infrastructure.CategoryRepository;
import by.ticketflow.ticket.admin.infrastructure.GroupMemberRepository;
import by.ticketflow.ticket.admin.infrastructure.SupportGroupRepository;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.CommentVisibility;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.knowledge.infrastructure.KnowledgeArticleRepository;
import by.ticketflow.ticket.ticket.api.TicketDtos.ClassificationRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CommentRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CreateTicketRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.EscalateRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.FeedbackRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.TransitionRequest;
import by.ticketflow.ticket.ticket.application.TicketService;
import by.ticketflow.ticket.user.domain.Role;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.RoleRepository;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Slf4j
@Component
@Profile("demo")
@org.springframework.core.annotation.Order(0)
@RequiredArgsConstructor
public class DemoDataSeeder implements ApplicationRunner {

    static final String PASSWORD = "Demo1234!";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final SupportGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final CategoryRepository categoryRepository;
    private final KnowledgeArticleRepository articleRepository;
    private final PasswordEncoder passwordEncoder;
    private final TicketService ticketService;
    private final Clock clock;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail("admin@ticketflow.by")) {
            log.info("Demo data already present");
            return;
        }
        String hash = passwordEncoder.encode(PASSWORD);
        UserAccount admin = user("admin@ticketflow.by", "Администратор Системы", UserRole.ADMIN, hash);
        UserAccount supervisor = user("supervisor@ticketflow.by", "Наталья Орлова", UserRole.SUPERVISOR, hash);
        UserAccount agent1 = user("agent1@ticketflow.by", "Алексей Морозов", UserRole.AGENT, hash);
        UserAccount agent2 = user("agent2@ticketflow.by", "Марина Ковалёва", UserRole.AGENT, hash);
        UserAccount agent3 = user("agent3@ticketflow.by", "Игорь Савицкий", UserRole.AGENT, hash);
        UserAccount agent4 = user("agent4@ticketflow.by", "Ольга Петрова", UserRole.AGENT, hash);
        UserAccount agent5 = user("agent5@ticketflow.by", "Павел Гринь", UserRole.AGENT, hash);
        UserAccount client1 = user("client1@ticketflow.by", "Елена Вишневская", UserRole.CLIENT, hash);
        UserAccount client2 = user("client2@ticketflow.by", "Дмитрий Крук", UserRole.CLIENT, hash);
        UserAccount client3 = user("client3@ticketflow.by", "Светлана Юревич", UserRole.CLIENT, hash);
        UserAccount client4 = user("client4@ticketflow.by", "Андрей Шевчик", UserRole.CLIENT, hash);

        SupportGroup line = group("Первая линия");
        SupportGroup infra = group("Инфраструктура и сеть");
        SupportGroup apps = group("Прикладная поддержка");
        SupportGroup billing = group("Биллинг");
        member(line, agent1);
        member(infra, agent2);
        member(apps, agent3);
        member(billing, agent4);
        member(line, agent5);
        member(infra, agent5);
        for (SupportGroup group : List.of(line, infra, apps, billing)) {
            member(group, supervisor);
        }
        seedArticles(supervisor);
        seedTickets(client1, client2, client3, client4, agent1, agent2, agent3, agent4);
        log.info("Demo data seeded");
    }

    private void seedTickets(
            UserAccount client1,
            UserAccount client2,
            UserAccount client3,
            UserAccount client4,
            UserAccount agent1,
            UserAccount agent2,
            UserAccount agent3,
            UserAccount agent4) {
        as(client1, () -> ticketService.create(new CreateTicketRequest(
                "Не могу войти в портал",
                "После смены пароля вход отклоняется с сообщением о неверных данных. Пробовала восстановить доступ через форму.",
                categoryId("ACCESS"))));

        var network = as(client2, () -> ticketService.create(new CreateTicketRequest(
                "Не подключается VPN",
                "Клиент VPN пишет, что сервер недоступен. Без туннеля не открываются внутренние ресурсы.",
                categoryId("NETWORK"))));
        run(agent2, () -> ticketService.take(network.ticket().id(), null));

        var email = as(client1, () -> ticketService.create(new CreateTicketRequest(
                "Не приходят письма от клиентов",
                "С утра во входящих пусто, хотя отправители видят, что сообщения ушли. Проверяла и веб-почту, и Outlook.",
                categoryId("EMAIL"))));
        run(agent3, () -> {
            ticketService.take(email.ticket().id(), null);
            ticketService.transition(email.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.addComment(email.ticket().id(), new CommentRequest(
                    "Проверяю очередь доставки и квоту ящика. Напишите, пожалуйста, адрес отправителя последнего письма.",
                    CommentVisibility.PUBLIC, null));
        });

        var printer = as(client3, () -> ticketService.create(new CreateTicketRequest(
                "Принтер на третьем этаже полосит",
                "Картридж новый, но страницы выходят с широкой белой полосой. Печать остановили до замены.",
                categoryId("HARDWARE"))));
        run(agent2, () -> {
            ticketService.take(printer.ticket().id(), null);
            ticketService.transition(printer.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.transition(printer.ticket().id(), new TransitionRequest(
                    TicketAction.WAIT_CUSTOMER,
                    "Подскажите, пожалуйста, инвентарный номер принтера и кабинет.",
                    null,
                    null));
        });

        var software = as(client2, () -> ticketService.create(new CreateTicketRequest(
                "Нужна установка редактора",
                "Для договора нужна программа для PDF. На портале заявок её нет, прошу поставить лицензионную версию.",
                categoryId("SOFTWARE"))));
        run(agent3, () -> {
            ticketService.take(software.ticket().id(), null);
            ticketService.transition(software.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.transition(software.ticket().id(), new TransitionRequest(
                    TicketAction.RESOLVE,
                    "Редактор установлен, ярлык на рабочем столе. Перезапустите компьютер, если программа не видна сразу.",
                    null,
                    null));
        });

        var invoice = as(client4, () -> ticketService.create(new CreateTicketRequest(
                "Нужен акт сверки за сентябрь",
                "Бухгалтерия просит акт сверки и копию счёта за сентябрь. В личном кабинете файла нет.",
                categoryId("BILLING"))));
        run(agent4, () -> {
            ticketService.take(invoice.ticket().id(), null);
            ticketService.transition(invoice.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.transition(invoice.ticket().id(), new TransitionRequest(
                    TicketAction.RESOLVE,
                    "Акт сверки и счёт отправлены на вашу почту. Проверьте папку входящих.",
                    null,
                    null));
        });
        run(client4, () -> {
            ticketService.transition(invoice.ticket().id(), new TransitionRequest(TicketAction.CLOSE, null, null, null));
            ticketService.feedback(invoice.ticket().id(), new FeedbackRequest(5, "Документы пришли быстро, спасибо."));
        });

        var general = as(client1, () -> ticketService.create(new CreateTicketRequest(
                "Как заказать пропуск для гостя",
                "Завтра приезжает подрядчик. Подскажите, где в портале оформляется разовый пропуск и за сколько часов.",
                categoryId("GENERAL"))));
        run(client1, () -> ticketService.transition(general.ticket().id(), new TransitionRequest(
                TicketAction.CANCEL, null, "Вопрос сняли, пропуск оформили через охрану.", null)));

        var access = as(client3, () -> ticketService.create(new CreateTicketRequest(
                "Нет доступа к общей папке проекта",
                "Папка \\\\files\\projects\\alpha открывается с отказом. Коллегам из соседнего отдела она видна.",
                categoryId("ACCESS"))));
        run(agent1, () -> {
            ticketService.take(access.ticket().id(), null);
            ticketService.transition(access.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.escalate(access.ticket().id(), new EscalateRequest(
                    group("Прикладная поддержка").getId(),
                    "Нужны права на файловом сервере, это уже не первая линия.",
                    null));
        });

        var outage = as(client4, () -> ticketService.create(new CreateTicketRequest(
                "Не открывается корпоративный портал",
                "С 9:10 портал недоступен у всего отдела. Страница не загружается ни из офиса, ни через VPN.",
                categoryId("OUTAGE"))));
        run(agent2, () -> ticketService.classify(outage.ticket().id(), new ClassificationRequest(
                null, Priority.CRITICAL, "Сбой затрагивает весь отдел, поднимаю приоритет.", null)));

        var reopen = as(client2, () -> ticketService.create(new CreateTicketRequest(
                "Снова отвалился VPN после настройки",
                "Вчера туннель заработал, сегодня утром снова ошибка проверки сертификата. Нужно повторить настройку.",
                categoryId("NETWORK"))));
        run(agent2, () -> {
            ticketService.take(reopen.ticket().id(), null);
            ticketService.transition(reopen.ticket().id(), new TransitionRequest(TicketAction.START, null, null, null));
            ticketService.transition(reopen.ticket().id(), new TransitionRequest(
                    TicketAction.RESOLVE,
                    "Сертификат перевыпущен, профиль VPN обновлён. Подключение проверено с вашей учётной записи.",
                    null,
                    null));
        });
        run(client2, () -> ticketService.transition(reopen.ticket().id(), new TransitionRequest(
                TicketAction.REOPEN, null, "После перезагрузки ошибка сертификата вернулась.", null)));
    }

    private void seedArticles(UserAccount author) {
        List<ArticleSeed> articles = List.of(
                article("ACCESS", ArticleStatus.PUBLISHED, "Сброс пароля от учётной записи",
                        """
                        Если вход отклоняется, сначала проверьте раскладку и Caps Lock. Пароль чувствителен к регистру, а почтовый адрес вводится полностью.

                        Самостоятельный сброс доступен на странице входа по ссылке «Забыли пароль». Письмо со ссылкой приходит в течение нескольких минут. Ссылка действует один час и открывается один раз.

                        Новый пароль должен содержать букву и цифру и не совпадать с тремя предыдущими. После смены завершите сессии на других устройствах. Если письмо не пришло, проверьте спам и создайте обращение в категорию доступа."""),
                article("NETWORK", ArticleStatus.PUBLISHED, "Настройка VPN на рабочем ноутбуке",
                        """
                        Клиент VPN ставится из корпоративного каталога программ. После установки импортируйте профиль, который присылает первая линия, и не меняйте адрес сервера вручную.

                        Для входа используется та же учётная запись, что и для почты, плюс одноразовый код из приложения. Сертификат обновляется автоматически раз в год.

                        Если туннель поднимается, но внутренние сайты не открываются, отключите сторонние прокси и перезапустите клиент. Ошибка «сервер недоступен» чаще всего означает, что ноутбук не в сети офиса и не в гостевом Wi-Fi с доступом наружу."""),
                article("ACCESS", ArticleStatus.PUBLISHED, "Двухфакторная аутентификация",
                        """
                        Второй фактор включается в профиле пользователя. Отсканируйте QR-код приложением и сохраните резервные коды в менеджере паролей, не в заметках на экране блокировки.

                        Код вводится после пароля и обновляется каждые 30 секунд. Если время на телефоне сбито, коды не подойдут: включите автоматическую установку времени.

                        При смене телефона сначала добавьте новое устройство, затем удалите старое. Потерянный телефон блокирует доступ: обратитесь в поддержку, сотрудник сверит личность и сбросит фактор."""),
                article("EMAIL", ArticleStatus.PUBLISHED, "Что делать, если не приходит почта",
                        """
                        Проверьте квоту ящика: при заполнении более 95 процентов новые письма откладываются. Очистите корзину и папку «Спам», затем подождите десять минут.

                        Попросите отправителя посмотреть отчёт о доставке. Ошибка почтового ящика и ошибка политики вложений выглядят по-разному: во втором случае уменьшите размер файла или пришлите ссылку.

                        Если не приходит только внешняя почта, а внутренняя доходит, это очередь антиспама. В обращении укажите время отправки и адрес отправителя, без текста письма с персональными данными."""),
                article("EMAIL", ArticleStatus.PUBLISHED, "Почта на телефоне",
                        """
                        На телефоне используйте официальное приложение или протокол IMAP. Учётная запись добавляется по адресу почты, сервер подставляется автоматически.

                        Не включайте POP3: он забирает письма с сервера и они пропадают в Outlook. Синхронизация календаря настраивается отдельно и не нужна для одной только почты.

                        Если приложение просит пароль приложения, создайте его в профиле после включения двухфакторной аутентификации. Обычный пароль в этом случае не подойдёт."""),
                article("NETWORK", ArticleStatus.PUBLISHED, "Медленный интернет в офисе",
                        """
                        Сначала поймите, медленно у одного человека или у кабинета. Тест с телефона через LTE и с ноутбука по кабелю разделяет проблему Wi-Fi и канала.

                        Большие загрузки и видеозвонки делят одну полосу. На время диагностики отключите облачные синхронизации. Запишите скорость и время замера.

                        Если проседает только внутренний портал, а внешние сайты открываются, это не интернет провайдера. Создайте обращение с категорией сети и приложите результат замера."""),
                article("HARDWARE", ArticleStatus.PUBLISHED, "Замена картриджа",
                        """
                        Картридж меняется без вызова инженера, если принтер на гарантийном обслуживании офиса и в шкафу этажа есть расходник нужной модели. Модель указана на передней крышке.

                        Перед установкой снимите защитную ленту. После замены напечатайте пробную страницу. Полосы вдоль листа чаще означают, что лента снята не до конца или загрязнилось стекло.

                        Пустой картридж сдайте администратору этажа. Не выбрасывайте его в обычную корзину. Если принтер пишет «неоригинальный расходник», создайте обращение: часть аппаратов ждёт разрешённый список."""),
                article("SOFTWARE", ArticleStatus.PUBLISHED, "Установка программы по заявке",
                        """
                        Программы из утверждённого каталога ставятся через портал самообслуживания. Заявка уходит руководителю, установка начинается после его согласия и обычно занимает один рабочий день.

                        Для программы вне каталога нужна лицензия и обоснование. Поддержка не ставит личные копии и сборки с неизвестных сайтов.

                        После установки перезагрузите компьютер. Если ярлык не появился, проверьте меню Пуск по названию. Ошибку установщика скопируйте в обращение целиком."""),
                article("BILLING", ArticleStatus.PUBLISHED, "Счёт и акт сверки",
                        """
                        Счета за услуги выставляются до пятого рабочего дня месяца. Копия лежит в личном кабинете в разделе «Документы». Если файла нет, обращение в биллинг ускоряет выгрузку.

                        Акт сверки готовится по запросу и покрывает указанный период. В тексте обращения напишите организацию, период и почту бухгалтера.

                        Оплата сопоставляется по номеру счёта в назначении платежа. Платёж без номера попадает в невыясненные и не закрывает долг автоматически."""),
                article("OUTAGE", ArticleStatus.PUBLISHED, "Как узнать статус работ при аварии",
                        """
                        Массовый сбой публикуется на статусной странице портала. Там есть время начала, затронутые услуги и ожидаемое восстановление. Обновление выходит не реже чем раз в тридцать минут.

                        Повторные обращения с тем же описанием не ускоряют ремонт, но помогают оценить масштаб. Одно обращение от отдела достаточно, если в теме указано «у всех».

                        После восстановления проверьте, что сессия портала не зависла: выйдите и войдите снова. Если услуга жива только у части сотрудников, это уже не авария, а отдельное обращение."""),
                article("ACCESS", ArticleStatus.PUBLISHED, "Доступ к общим папкам",
                        """
                        Права на папку выдаёт владелец каталога, а не первая линия напрямую. В обращении укажите полный путь, нужный уровень (чтение или изменение) и срок, если доступ временный.

                        Отказ «отказано в доступе» при видимой папке означает, что учётная запись не в группе безопасности. Отказ «сетевой путь не найден» — это уже сеть или VPN.

                        После добавления в группу нужно выйти из Windows и войти снова, иначе старый билет доступа ещё действует. Проверка с другого компьютера это подтверждает."""),
                article("HARDWARE", ArticleStatus.PUBLISHED, "Перенос данных на новый ноутбук",
                        """
                        Новый ноутбук выдаётся с чистым профилем. Почта и файлы из облака подтягиваются после входа. Локальные папки «Документы» и «Рабочий стол» нужно скопировать до сдачи старого устройства.

                        Не переносите папку профиля целиком: вместе с ней приедут сломанные настройки. Скопируйте только рабочие каталоги и проверьте, что файлы открываются.

                        Старый ноутбук сдаётся в тот же день, пароль на нём сбрасывает поддержка. Если на диске были личные фотографии, удалите их заранее: после сброса восстановление невозможно."""),
                article("SOFTWARE", ArticleStatus.DRAFT, "Черновик: обновление офисного пакета",
                        """
                        Этот текст ещё не опубликован. Планируется описать окно обновления офисного пакета и что делать, если документ открыт в режиме совместимости.

                        Черновик виден сотрудникам поддержки и не показывается клиентам в базе знаний.

                        Перед публикацией руководитель проверит шаги на тестовом ноутбуке и дополнит раздел про надстройки."""),
                article("GENERAL", ArticleStatus.DRAFT, "Черновик: как оформить консультацию",
                        """
                        Короткая памятка для клиентов, которые не уверены в категории. Пока статья в черновике и на портале не отображается.

                        В опубликованной версии будет список вопросов, с которыми лучше сразу идти в обращение, и список тех, что закрывает база знаний.

                        Автор дополняет примеры из реальных обращений первой линии."""));
        for (ArticleSeed seed : articles) {
            KnowledgeArticle article = new KnowledgeArticle();
            article.setTitle(seed.title());
            article.setContent(seed.content().strip());
            article.setCategory(categoryRepository.findAll().stream()
                    .filter(category -> category.getCode().equals(seed.categoryCode()))
                    .findFirst()
                    .orElseThrow());
            article.setStatus(seed.status());
            article.setAuthor(author);
            if (seed.status() == ArticleStatus.PUBLISHED) {
                article.setPublishedAt(clock.instant());
            }
            articleRepository.save(article);
        }
    }

    private UserAccount user(String email, String name, UserRole role, String hash) {
        Role entity = roleRepository.findByCode(role).orElseThrow();
        UserAccount user = new UserAccount();
        user.setEmail(email);
        user.setFullName(name);
        user.setPasswordHash(hash);
        user.setRole(entity);
        user.setStatus(UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    private SupportGroup group(String name) {
        return groupRepository.findByName(name).orElseThrow();
    }

    private void member(SupportGroup group, UserAccount user) {
        if (memberRepository.existsByIdGroupIdAndIdUserId(group.getId(), user.getId())) {
            return;
        }
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(group.getId(), user.getId()));
        member.setGroup(group);
        member.setUser(user);
        member.setJoinedAt(clock.instant());
        memberRepository.save(member);
    }

    private Long categoryId(String code) {
        return categoryRepository.findAll().stream()
                .filter(category -> category.getCode().equals(code))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    private void run(UserAccount user, Runnable action) {
        as(user, () -> {
            action.run();
            return null;
        });
    }

    private <T> T as(UserAccount user, java.util.function.Supplier<T> action) {
        CurrentUser current = new CurrentUser(user.getId(), user.getEmail(), user.getRole().getCode());
        var authentication = new UsernamePasswordAuthenticationToken(
                current, null, List.of(new SimpleGrantedAuthority("ROLE_" + current.role().name())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static ArticleSeed article(String code, ArticleStatus status, String title, String content) {
        return new ArticleSeed(code, status, title, content);
    }

    private record ArticleSeed(String categoryCode, ArticleStatus status, String title, String content) {
    }
}
