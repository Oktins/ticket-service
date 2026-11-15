package by.ticketflow.ticket.admin.application;

import by.ticketflow.ticket.admin.domain.SystemSetting;
import by.ticketflow.ticket.admin.infrastructure.SystemSettingRepository;
import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.SettingValueType;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SettingsService {

    private final SystemSettingRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<SystemSetting> list() {
        return repository.findAllByOrderByKeyAsc();
    }

    @Cacheable(cacheNames = CacheConfig.SETTINGS, key = "#key")
    @Transactional(readOnly = true)
    public String getRequired(String key) {
        return require(key).getValue();
    }

    @Transactional(readOnly = true)
    public int getInt(String key) {
        return Integer.parseInt(getRequired(key));
    }

    @Transactional(readOnly = true)
    public boolean getBoolean(String key) {
        return Boolean.parseBoolean(getRequired(key));
    }

    @Transactional(readOnly = true)
    public double getDecimal(String key) {
        return Double.parseDouble(getRequired(key));
    }

    @CacheEvict(cacheNames = CacheConfig.SETTINGS, key = "#key")
    @Transactional
    public SystemSetting update(String key, String rawValue, Long updatedBy) {
        SystemSetting setting = require(key);
        String value = rawValue == null ? "" : rawValue.trim();
        validate(setting.getValueType(), value);
        setting.setValue(value);
        setting.setUpdatedBy(updatedBy);
        setting.setUpdatedAt(clock.instant());
        return setting;
    }

    private SystemSetting require(String key) {
        return repository.findById(key).orElseThrow(() -> new NotFoundException("Настройка не найдена"));
    }

    static void validate(SettingValueType type, String value) {
        boolean ok = switch (type) {
            case BOOLEAN -> value.equals("true") || value.equals("false");
            case INTEGER -> value.matches("-?\\d+");
            case DECIMAL -> value.matches("-?\\d+(\\.\\d+)?");
            case STRING -> !value.isEmpty() && value.length() <= 500;
        };
        if (!ok) {
            throw new BusinessRuleViolationException("Значение не соответствует типу " + type);
        }
    }
}
