import { Button, Result } from 'antd'
import { Link } from 'react-router'

export function ForbiddenPage() {
  return (
    <Result
      status="403"
      title="Недостаточно прав"
      subTitle="Этот раздел недоступен для вашей роли."
      extra={
        <Link to="/">
          <Button type="primary">На главную</Button>
        </Link>
      }
    />
  )
}
