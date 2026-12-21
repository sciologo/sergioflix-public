from types import SimpleNamespace
from unittest.mock import Mock

from app import postgres_start as pg


def test_local_start(tmp_path, monkeypatch):
    monkeypatch.setattr(pg, "ROOT", tmp_path)
    data = tmp_path / "private" / "postgres17"
    data.mkdir(parents=True)
    settings = SimpleNamespace(pg_bin=str(tmp_path), database_url=Mock())
    settings.database_url.get_secret_value.return_value = "host=127.0.0.1 port=55440"
    run = Mock(side_effect=[3, 0, 0])
    assert pg.ensure_native(settings, run, None) == 1
    run.assert_not_called()
    (data / "PG_VERSION").write_text("17")
    connect = Mock()
    from unittest.mock import MagicMock
    connect.return_value = MagicMock()
    db = connect.return_value.__enter__.return_value
    db.execute.return_value.fetchone.return_value = (str(data),)
    monkeypatch.setattr(pg.psycopg, "connect", connect)
    assert pg.ensure_native(settings, run, None) == 0
    assert run.call_args.args[0][-1] == "start"
    db.execute.return_value.fetchone.return_value = (str(tmp_path),)
    assert pg.ensure_native(settings, run, None) == 1
    assert run.call_args.args[0][-1] == "status"
